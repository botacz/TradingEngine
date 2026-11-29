import database.DatabaseFactory
import engine.TradingEngine
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import marketdata.BinanceMarketDataService
import repository.OrderRepository
import repository.PortfolioRepository
import repository.TradeRepository
import repository.UserRepository
import routes.TradeBroadcaster
import routes.configureRouting
import routes.configureSecurity
import routes.configureSerialization
import routes.configureStatusPages
import routes.configureWebSockets

fun main() {
    DatabaseFactory.init()

    val portfolioRepository = PortfolioRepository()
    val tradeRepository = TradeRepository()
    val orderRepository = OrderRepository()
    val userRepository = UserRepository()
    val tradeBroadcaster = TradeBroadcaster()

    val engine = TradingEngine(
        portfolioRepository = portfolioRepository,
        tradeRepository = tradeRepository,
        orderRepository = orderRepository,
        onTradeExecuted = { trade -> tradeBroadcaster.broadcastTrade(trade) }
    )

    if (System.getenv("ENABLE_BINANCE_FEED")?.toBoolean() == true) {
        val binanceService = BinanceMarketDataService(engine)
        binanceService.start()
    }

    println("Starting TradingEngine HTTP & WebSocket Server on port 8081...")

    embeddedServer(Netty, port = 8081) {
        configureSerialization()
        configureStatusPages()
        configureSecurity()
        configureWebSockets(tradeBroadcaster)
        configureRouting(engine, tradeRepository, userRepository)
    }.start(wait = true)
}
