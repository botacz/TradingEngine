package marketdata

import engine.TradingEngine
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.math.BigDecimal

@Serializable
data class BinanceTradeEvent(
    val e: String? = null,
    val s: String? = null,
    val p: String? = null,
    val q: String? = null,
    val T: Long? = null
)

class BinanceMarketDataService(
    private val engine: TradingEngine,
    private val streamUrl: String = "wss://stream.binance.com:9443/ws/btcusdt@trade",
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) {
    private val client = HttpClient(CIO) {
        install(WebSockets)
    }
    private var job: Job? = null
    private val json = Json { ignoreUnknownKeys = true }

    fun start() {
        if (job?.isActive == true) return

        job = scope.launch {
            while (isActive) {
                try {
                    client.webSocket(urlString = streamUrl) {
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                val text = frame.readText()
                                try {
                                    val event = json.decodeFromString<BinanceTradeEvent>(text)
                                    val price = event.p?.toBigDecimalOrNull()
                                    if (price != null && price > BigDecimal.ZERO) {
                                        val symbol = if (event.s?.startsWith("BTC") == true) "BTC" else (event.s ?: "BTC")
                                        engine.onMarketPriceUpdate(symbol, price)
                                    }
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    break
                } catch (_: Exception) {
                    delay(3000)
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        client.close()
    }
}
