package io.statespace.persistence

import io.statespace.domain.model.*
import io.statespace.persistence.repository.*
import io.statespace.persistence.config.*
import zio.*
import zio.test.*
import zio.test.Assertion.*
import java.time.Instant
import java.util.UUID

/** Integration test for PostgresPaymentRepository
  *
  * Prerequisites: PostgreSQL must be running (docker-compose up)
  * Database: payment_workflows
  * User: payment_user
  * Password: payment_pass
  *
  * Run with: sbt "persistence/test"
  */
object PostgresPaymentRepositorySpec extends ZIOSpecDefault:

  def spec = suite("PostgresPaymentRepository")(
    test("save and find a pending payment") {
      for
        repo    <- ZIO.service[PaymentRepository]
        id      = PaymentId.random()
        amount  = Money.unsafe(100.50)
        pending = PaymentState.Pending(id, amount, Instant.now())

        // Save payment
        _      <- repo.save(pending)
        // Find it back
        found  <- repo.findById(id)
        // Clean up
        _      <- repo.delete(id)
      yield assertTrue(found.isDefined) &&
        assertTrue(found.get.paymentId == id) &&
        assertTrue(found.get.paymentAmount.contains(amount))
    },
    test("save and update a payment through state transitions") {
      for
        repo <- ZIO.service[PaymentRepository]
        id   = PaymentId.random()

        // Create pending payment
        pending = PaymentState.Pending(id, Money.unsafe(200.00), Instant.now())
        _       <- repo.save(pending)

        // Authorize it
        authCode   = AuthCode("auth-xyz-123").toOption.get
        authorized = PaymentState.Authorized(id, Money.unsafe(200.00), authCode, Instant.now())
        _          <- repo.update(authorized)

        // Find it back
        found <- repo.findById(id)

        // Clean up
        _ <- repo.delete(id)
      yield assertTrue(found.isDefined) &&
        assertTrue(found.get.isInstanceOf[PaymentState.Authorized]) &&
        assertTrue(found.get.paymentId == id)
    },
    test("save pending, authorize, capture - full flow") {
      for
        repo <- ZIO.service[PaymentRepository]
        id   = PaymentId.random()

        // 1. Pending
        pending = PaymentState.Pending(id, Money.unsafe(500.00), Instant.now())
        _       <- repo.save(pending)

        // 2. Authorized
        authCode   = AuthCode("auth-abc").toOption.get
        authorized = PaymentState.Authorized(id, Money.unsafe(500.00), authCode, Instant.now())
        _          <- repo.update(authorized)

        // 3. Captured
        txId     = TransactionId("tx-123456").toOption.get
        captured = PaymentState.Captured(id, Money.unsafe(500.00), txId, Instant.now())
        _        <- repo.update(captured)

        // Verify final state
        found <- repo.findById(id)

        // Clean up
        _ <- repo.delete(id)
      yield assertTrue(found.isDefined) &&
        assertTrue(found.get.isInstanceOf[PaymentState.Captured])
    },
    test("save a failed payment") {
      for
        repo <- ZIO.service[PaymentRepository]
        id   = PaymentId.random()

        failed = PaymentState.Failed(id, FailureReason.InsufficientFunds, Instant.now())
        _      <- repo.save(failed)

        found <- repo.findById(id)

        // Clean up
        _ <- repo.delete(id)
      yield assertTrue(found.isDefined) &&
        assertTrue(found.get.isInstanceOf[PaymentState.Failed])
    },
    test("findById returns None for non-existent payment") {
      for
        repo  <- ZIO.service[PaymentRepository]
        id    = PaymentId(UUID.fromString("00000000-0000-0000-0000-999999999999"))
        found <- repo.findById(id)
      yield assertTrue(found.isEmpty)
    },
    test("listAll returns all saved payments") {
      for
        repo <- ZIO.service[PaymentRepository]
        id1  = PaymentId.random()
        id2  = PaymentId.random()

        payment1 = PaymentState.Pending(id1, Money.unsafe(100.00), Instant.now())
        payment2 = PaymentState.Pending(id2, Money.unsafe(200.00), Instant.now())

        _   <- repo.save(payment1)
        _   <- repo.save(payment2)
        all <- repo.listAll()

        // Clean up
        _ <- repo.delete(id1)
        _ <- repo.delete(id2)
      yield assertTrue(all.exists(_.paymentId == id1)) &&
        assertTrue(all.exists(_.paymentId == id2))
    },
    test("delete removes a payment") {
      for
        repo    <- ZIO.service[PaymentRepository]
        id      = PaymentId.random()
        payment = PaymentState.Pending(id, Money.unsafe(50.00), Instant.now())

        _            <- repo.save(payment)
        foundBefore  <- repo.findById(id)
        _            <- repo.delete(id)
        foundAfter   <- repo.findById(id)
      yield assertTrue(foundBefore.isDefined) &&
        assertTrue(foundAfter.isEmpty)
    }
  ).provide(
    DatabaseConfig.testPool,
    PostgresPaymentRepository.layer
  ) @@ TestAspect.sequential // Run tests sequentially to avoid DB conflicts
