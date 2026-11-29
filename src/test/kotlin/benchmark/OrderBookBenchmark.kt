package benchmark

import engine.Order
import engine.OrderBook
import engine.OrderType
import org.openjdk.jmh.annotations.*
import java.math.BigDecimal
import java.util.concurrent.TimeUnit

@State(Scope.Benchmark)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 2, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
open class OrderBookBenchmark {

    private lateinit var orderBook: OrderBook
    private var counter = 0L

    @Setup(Level.Iteration)
    fun setUp() {
        orderBook = OrderBook("BTC")
        for (i in 1..100) {
            orderBook.addOrder(
                Order("INIT-$i", "user-$i", "BTC", (50000 + i).toBigDecimal(), BigDecimal.ONE, OrderType.SELL)
            )
        }
    }

    @Benchmark
    fun benchmarkOrderMatching(): Int {
        val id = "B-${++counter}"
        orderBook.addOrder(
            Order(id, "buyer", "BTC", BigDecimal("55000"), BigDecimal.ONE, OrderType.BUY)
        )
        return orderBook.matchOrders().size
    }
}
