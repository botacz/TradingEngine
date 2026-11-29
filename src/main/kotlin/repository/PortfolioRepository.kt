package repository

import database.PortfoliosTable
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.upsert
import java.math.BigDecimal

data class Balance(
    val free: BigDecimal,
    val locked: BigDecimal
)

class PortfolioRepository {

    fun getBalances(userId: String): Map<String, Balance> {
        return transaction {
            PortfoliosTable
                .selectAll()
                .where { PortfoliosTable.userId eq userId }
                .associate {
                    it[PortfoliosTable.currency] to Balance(
                        free = it[PortfoliosTable.freeBalance],
                        locked = it[PortfoliosTable.lockedBalance]
                    )
                }
        }
    }

    fun saveBalance(userId: String, currency: String, free: BigDecimal, locked: BigDecimal) {
        transaction {
            PortfoliosTable.upsert {
                it[PortfoliosTable.userId] = userId
                it[PortfoliosTable.currency] = currency
                it[PortfoliosTable.freeBalance] = free
                it[PortfoliosTable.lockedBalance] = locked
            }
        }
    }
}
