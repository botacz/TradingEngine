package database

import org.jetbrains.exposed.sql.Table

object UsersTable : Table("users") {
    val id = varchar("id", 64)
    val username = varchar("username", 64).uniqueIndex()
    val passwordHash = varchar("password_hash", 256)
    val createdAt = long("created_at")

    override val primaryKey = PrimaryKey(id)
}

object PortfoliosTable : Table("portfolios") {
    val userId = varchar("user_id", 64)
    val currency = varchar("currency", 10)
    val freeBalance = decimal("free_balance", 30, 8)
    val lockedBalance = decimal("locked_balance", 30, 8)

    override val primaryKey = PrimaryKey(userId, currency)
}

object TradesTable : Table("trades") {
    val id = varchar("id", 64)
    val symbol = varchar("symbol", 10)
    val price = decimal("price", 30, 8)
    val quantity = decimal("quantity", 30, 8)
    val buyerId = varchar("buyer_id", 64)
    val sellerId = varchar("seller_id", 64)
    val timestamp = long("timestamp")

    override val primaryKey = PrimaryKey(id)
}

object OrdersTable : Table("orders") {
    val id = varchar("id", 64)
    val userId = varchar("user_id", 64)
    val symbol = varchar("symbol", 10)
    val price = decimal("price", 30, 8).nullable()
    val quantity = decimal("quantity", 30, 8)
    val side = varchar("side", 10)
    val execution = varchar("execution", 20)
    val status = varchar("status", 20)
    val stopPrice = decimal("stop_price", 30, 8).nullable()
    val takeProfitPrice = decimal("take_profit_price", 30, 8).nullable()
    val ocoGroupId = varchar("oco_group_id", 64).nullable()
    val timestamp = long("timestamp")

    override val primaryKey = PrimaryKey(id)
}
