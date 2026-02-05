package io.statespace.persistence.config

import zio.*
import zio.jdbc.*

/** Database configuration for PostgreSQL connection pool
  *
  * Simple configuration for Phase 1 (local development)
  */
object DatabaseConfig:

  /** Create ZConnectionPool for local development (matches docker-compose.yml) */
  val testPool: ZLayer[Any, Throwable, ZConnectionPool] =
    ZLayer.make[ZConnectionPool](
      ZConnectionPool.postgres(
        host = "localhost",
        port = 5432,
        database = "payment_workflows",
        props = Map(
          "user"     -> "payment_user",
          "password" -> "payment_pass"
        )
      ),
      ZLayer.succeed(ZConnectionPoolConfig.default)
    )
