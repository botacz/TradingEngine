package engine

import repository.Balance
import repository.PortfolioRepository
import util.toBaseCurrency
import java.math.BigDecimal

class UserPortfolio(
    val id: String,
    private val repository: PortfolioRepository
) {
    val tradeHistory = mutableListOf<Trade>()

    fun addMoney(amount: BigDecimal, currency: String) {
        val current = repository.getBalances(id)[currency] ?: Balance(BigDecimal.ZERO, BigDecimal.ZERO)
        val newFree = current.free + amount
        repository.saveBalance(id, currency, newFree, current.locked)
    }

    fun removeMoney(amount: BigDecimal, currency: String) {
        if (!hasEnoughBalance(amount, currency)) {
            throw IllegalArgumentException("Cannot remove $amount $currency. Insufficient funds.")
        }
        val current = repository.getBalances(id)[currency] ?: Balance(BigDecimal.ZERO, BigDecimal.ZERO)
        val newFree = current.free - amount
        repository.saveBalance(id, currency, newFree, current.locked)
    }

    fun lockFunds(amount: BigDecimal, currency: String) {
        if (!hasEnoughBalance(amount, currency)) {
            throw IllegalArgumentException("Insufficient free funds to lock: $amount $currency")
        }
        val current = repository.getBalances(id)[currency] ?: Balance(BigDecimal.ZERO, BigDecimal.ZERO)
        val newFree = current.free - amount
        val newLocked = current.locked + amount
        repository.saveBalance(id, currency, newFree, newLocked)
    }

    fun unlockFunds(amount: BigDecimal, currency: String) {
        val current = repository.getBalances(id)[currency] ?: Balance(BigDecimal.ZERO, BigDecimal.ZERO)
        val unlockAmount = minOf(current.locked, amount)
        val newFree = current.free + unlockAmount
        val newLocked = current.locked - unlockAmount
        repository.saveBalance(id, currency, newFree, newLocked)
    }

    fun deductLockedFunds(amount: BigDecimal, currency: String) {
        val current = repository.getBalances(id)[currency] ?: Balance(BigDecimal.ZERO, BigDecimal.ZERO)
        if (current.locked < amount) {
            throw IllegalArgumentException("Cannot deduct $amount $currency from locked balance of ${current.locked}")
        }
        val newLocked = current.locked - amount
        repository.saveBalance(id, currency, current.free, newLocked)
    }

    fun hasEnoughBalance(amount: BigDecimal, currency: String): Boolean {
        val current = repository.getBalances(id)[currency] ?: Balance(BigDecimal.ZERO, BigDecimal.ZERO)
        return current.free >= amount
    }

    fun getFreeBalance(currency: String): BigDecimal {
        return repository.getBalances(id)[currency]?.free ?: BigDecimal.ZERO
    }

    fun getLockedBalance(currency: String): BigDecimal {
        return repository.getBalances(id)[currency]?.locked ?: BigDecimal.ZERO
    }

    fun processTrade(trade: Trade, orderType: OrderType, fromLocked: Boolean = true) {
        val totalUsd = trade.totalValue()
        val baseCurrency = trade.symbol.toBaseCurrency()

        when (orderType) {
            OrderType.BUY -> {
                if (fromLocked) {
                    deductLockedFunds(totalUsd, "USD")
                } else {
                    removeMoney(totalUsd, "USD")
                }
                addMoney(trade.quantity, baseCurrency)
            }
            OrderType.SELL -> {
                if (fromLocked) {
                    deductLockedFunds(trade.quantity, baseCurrency)
                } else {
                    removeMoney(trade.quantity, baseCurrency)
                }
                addMoney(totalUsd, "USD")
            }
        }
        tradeHistory.add(trade)
    }

    fun getBalances(): Map<String, Balance> {
        return repository.getBalances(id)
    }
}
