package repository

import database.UsersTable
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.util.UUID

data class UserRecord(
    val id: String,
    val username: String,
    val passwordHash: String,
    val createdAt: Long
)

class UserRepository {

    fun createUser(username: String, passwordHash: String): UserRecord {
        val user = UserRecord(
            id = "USR-${UUID.randomUUID().toString().take(8)}",
            username = username,
            passwordHash = passwordHash,
            createdAt = System.currentTimeMillis()
        )

        transaction {
            UsersTable.insert {
                it[id] = user.id
                it[UsersTable.username] = user.username
                it[UsersTable.passwordHash] = user.passwordHash
                it[createdAt] = user.createdAt
            }
        }

        return user
    }

    fun findByUsername(username: String): UserRecord? {
        return transaction {
            UsersTable.selectAll()
                .where { UsersTable.username eq username }
                .map {
                    UserRecord(
                        id = it[UsersTable.id],
                        username = it[UsersTable.username],
                        passwordHash = it[UsersTable.passwordHash],
                        createdAt = it[UsersTable.createdAt]
                    )
                }
                .singleOrNull()
        }
    }

    fun findById(id: String): UserRecord? {
        return transaction {
            UsersTable.selectAll()
                .where { UsersTable.id eq id }
                .map {
                    UserRecord(
                        id = it[UsersTable.id],
                        username = it[UsersTable.username],
                        passwordHash = it[UsersTable.passwordHash],
                        createdAt = it[UsersTable.createdAt]
                    )
                }
                .singleOrNull()
        }
    }
}
