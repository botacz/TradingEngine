import database.OrdersTable
import database.PortfoliosTable
import database.TradesTable
import database.UsersTable
import engine.Order
import engine.OrderExecution
import engine.OrderType
import engine.TradingEngine
import engine.UserPortfolio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import repository.OrderRepository
import repository.PortfolioRepository
import repository.TradeRepository
import java.math.BigDecimal
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ConcurrencyTest {

    private lateinit var portfolioRepository: PortfolioRepository
    private lateinit var tradeRepository: TradeRepository
    private lateinit var orderRepository: OrderRepository
    private lateinit var engine: TradingEngine

    @BeforeTest
    fun setup() {
        Database.connect(
            url = "jdbc:h2:mem:test_concurrency;DB_CLOSE_DELAY=-1;",
            driver = "org.h2.Driver"
        )
        transaction {
            SchemaUtils.drop(UsersTable, PortfoliosTable, TradesTable, OrdersTable)
            SchemaUtils.create(UsersTable, PortfoliosTable, TradesTable, OrdersTable)
        }
        portfolioRepository = PortfolioRepository()
        tradeRepository = TradeRepository()
        orderRepository = OrderRepository()
        engine = TradingEngine(portfolioRepository, tradeRepository, orderRepository)
    }

    @Test
    fun `should prevent double spending when multiple threads submit orders simultaneously`() = runBlocking {
        val user = UserPortfolio("concurrent-user", portfolioRepository)
        user.addMoney("100".toBigDecimal(), "USD")

        val concurrencyCount = 10
        val successCounter = AtomicInteger(0)
        val failureCounter = AtomicInteger(0)

        val jobs = (1..concurrencyCount).map { i ->
            async(Dispatchers.IO) {
                val order = Order(
                    id = "ORD-CONC-$i",
                    userId = user.id,
                    symbol = "BTC",
                    price = "100".toBigDecimal(),
                    quantity = "1".toBigDecimal(),
                    type = OrderType.BUY,
                    execution = OrderExecution.LIMIT
                )
                try {
                    engine.placeOrder(user, order)
                    successCounter.incrementAndGet()
                } catch (e: IllegalArgumentException) {
                    failureCounter.incrementAndGet()
                }
            }
        }

        jobs.awaitAll()

        assertEquals(1, successCounter.get())
        assertEquals(concurrencyCount - 1, failureCounter.get())
        assertEquals(0, BigDecimal.ZERO.compareTo(user.getFreeBalance("USD")))
        assertEquals(0, "100".toBigDecimal().compareTo(user.getLockedBalance("USD")))
    }

    @Test
    fun `should handle concurrent orders from multiple users without race conditions`() = runBlocking {
        val numberOfTraders = 10
        val buyers = (1..numberOfTraders).map { i ->
            val buyer = UserPortfolio("buyer-$i", portfolioRepository)
            buyer.addMoney("60000".toBigDecimal(), "USD")
            buyer
        }
        val sellers = (1..numberOfTraders).map { i ->
            val seller = UserPortfolio("seller-$i", portfolioRepository)
            seller.addMoney("1".toBigDecimal(), "BTC")
            seller
        }

        val allJobs = buyers.mapIndexed { index, buyer ->
            async(Dispatchers.IO) {
                val buyOrder = Order(
                    id = "BUY-$index",
                    userId = buyer.id,
                    symbol = "BTC",
                    price = "60000".toBigDecimal(),
                    quantity = "1".toBigDecimal(),
                    type = OrderType.BUY,
                    execution = OrderExecution.LIMIT
                )
                engine.placeOrder(buyer, buyOrder)
            }
        } + sellers.mapIndexed { index, seller ->
            async(Dispatchers.IO) {
                val sellOrder = Order(
                    id = "SELL-$index",
                    userId = seller.id,
                    symbol = "BTC",
                    price = "60000".toBigDecimal(),
                    quantity = "1".toBigDecimal(),
                    type = OrderType.SELL,
                    execution = OrderExecution.LIMIT
                )
                engine.placeOrder(seller, sellOrder)
            }
        }

        allJobs.awaitAll()

        val allTrades = tradeRepository.getTradesForUser("buyer-1")
        assertEquals(true, allTrades.isNotEmpty() || buyers.any { it.getFreeBalance("BTC") > BigDecimal.ZERO })
    }
}
