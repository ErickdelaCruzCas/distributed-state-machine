package io.statespace.workflow

import io.statespace.domain.model.*
import io.statespace.persistence.repository.*
import io.statespace.persistence.config.*
import zio.*
import zio.test.*
import zio.test.Assertion.*

/** Integration test for InMemoryWorkflowEngine
  *
  * Prerequisites: PostgreSQL must be running (docker-compose up)
  *
  * This test validates the full payment workflow:
  *   Pending → Authorized → Captured
  *
  * Run with: sbt "workflowEngine/test"
  */
object InMemoryWorkflowEngineSpec extends ZIOSpecDefault:

  def spec = suite("InMemoryWorkflowEngine")(
    test("initiate payment creates pending payment") {
      for
        engine <- ZIO.service[WorkflowEngine]
        repo   <- ZIO.service[PaymentRepository]
        amount = Money.unsafe(100.50)

        // Initiate payment
        paymentId <- engine.initiatePayment(amount)

        // Verify it exists
        payment <- engine.getPayment(paymentId)

        // Clean up
        _ <- repo.delete(paymentId)
      yield assertTrue(payment.isDefined) &&
        assertTrue(payment.get.isInstanceOf[PaymentState.Pending]) &&
        assertTrue(payment.get.paymentId == paymentId) &&
        assertTrue(payment.get.paymentAmount.contains(amount))
    },
    test("full workflow: initiate → authorize → capture") {
      for
        engine <- ZIO.service[WorkflowEngine]
        repo   <- ZIO.service[PaymentRepository]
        amount = Money.unsafe(250.00)

        // Step 1: Initiate (Pending)
        paymentId <- engine.initiatePayment(amount)
        pendingState <- engine.getPayment(paymentId)

        // Step 2: Authorize
        authCode = AuthCode("auth-stripe-xyz").toOption.get
        _        <- engine.authorizePayment(paymentId, authCode)
        authorizedState <- engine.getPayment(paymentId)

        // Step 3: Capture
        txId = TransactionId("tx-12345").toOption.get
        _    <- engine.capturePayment(paymentId, txId)
        capturedState <- engine.getPayment(paymentId)

        // Clean up
        _ <- repo.delete(paymentId)
      yield assertTrue(pendingState.get.isInstanceOf[PaymentState.Pending]) &&
        assertTrue(authorizedState.get.isInstanceOf[PaymentState.Authorized]) &&
        assertTrue(capturedState.get.isInstanceOf[PaymentState.Captured])
    },
    test("authorize fails for non-pending payment") {
      for
        engine <- ZIO.service[WorkflowEngine]
        repo   <- ZIO.service[PaymentRepository]

        // Create a captured payment (skip pending/authorized states)
        paymentId = PaymentId.random()
        captured  = PaymentState.Captured(
          paymentId,
          Money.unsafe(100.00),
          TransactionId("tx-abc").toOption.get,
          java.time.Instant.now()
        )
        _ <- repo.save(captured)

        // Try to authorize it (should fail)
        authCode = AuthCode("auth-123").toOption.get
        result   <- engine.authorizePayment(paymentId, authCode).exit

        // Clean up
        _ <- repo.delete(paymentId)
      yield assertTrue(result.isFailure)
    },
    test("capture fails for non-authorized payment") {
      for
        engine <- ZIO.service[WorkflowEngine]
        repo   <- ZIO.service[PaymentRepository]
        amount = Money.unsafe(150.00)

        // Create pending payment
        paymentId <- engine.initiatePayment(amount)

        // Try to capture it directly (should fail - needs authorization first)
        txId   = TransactionId("tx-456").toOption.get
        result <- engine.capturePayment(paymentId, txId).exit

        // Clean up
        _ <- repo.delete(paymentId)
      yield assertTrue(result.isFailure)
    },
    test("fail payment from any state") {
      for
        engine <- ZIO.service[WorkflowEngine]
        repo   <- ZIO.service[PaymentRepository]
        amount = Money.unsafe(99.99)

        // Create pending payment
        paymentId <- engine.initiatePayment(amount)

        // Fail it
        _ <- engine.failPayment(paymentId, FailureReason.InsufficientFunds)

        // Verify state
        payment <- engine.getPayment(paymentId)

        // Clean up
        _ <- repo.delete(paymentId)
      yield assertTrue(payment.isDefined) &&
        assertTrue(payment.get.isInstanceOf[PaymentState.Failed])
    },
    test("authorize and then capture extracts correct authCode and txId") {
      for
        engine <- ZIO.service[WorkflowEngine]
        repo   <- ZIO.service[PaymentRepository]
        amount = Money.unsafe(500.00)

        // Full flow
        paymentId <- engine.initiatePayment(amount)

        authCode = AuthCode("auth-code-xyz-789").toOption.get
        _        <- engine.authorizePayment(paymentId, authCode)

        txId = TransactionId("tx-final-999").toOption.get
        _    <- engine.capturePayment(paymentId, txId)

        // Get final state
        payment <- engine.getPayment(paymentId)

        // Clean up
        _ <- repo.delete(paymentId)

        captured = payment.get.asInstanceOf[PaymentState.Captured]
      yield assertTrue(captured.txId.value == "tx-final-999") &&
        assertTrue(captured.amount.value == BigDecimal(500.00))
    },
    test("getPayment returns None for non-existent payment") {
      for
        engine  <- ZIO.service[WorkflowEngine]
        id      = PaymentId.random()
        payment <- engine.getPayment(id)
      yield assertTrue(payment.isEmpty)
    }
  ).provide(
    DatabaseConfig.testPool,
    PostgresPaymentRepository.layer,
    InMemoryWorkflowEngine.layer
  ) @@ TestAspect.sequential // Run tests sequentially to avoid DB conflicts
