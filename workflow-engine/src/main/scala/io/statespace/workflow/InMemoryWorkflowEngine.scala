package io.statespace.workflow

import io.statespace.domain.model.*
import io.statespace.domain.transitions.PaymentTransitions
import io.statespace.persistence.repository.PaymentRepository
import zio.*
import java.time.Instant

/** Simple in-memory workflow engine
  *
  * Executes payment workflows in-process without external orchestration.
  *
  * Pattern: Load → Transform → Save
  *   1. Load current state from repository
  *   2. Apply pure domain transition (PaymentTransitions)
  *   3. Save new state to repository
  *
  * This is NOT production-ready (no retries, no error handling, no distributed execution).
  * Phase 1.6 will replace this with TemporalWorkflowEngine.
  */
class InMemoryWorkflowEngine(repository: PaymentRepository) extends WorkflowEngine:

  override def initiatePayment(amount: Money): Task[PaymentId] =
    for
      id <- ZIO.succeed(PaymentId.random())
      timestamp <- Clock.instant
      pendingPayment = PaymentState.Pending(id, amount, timestamp)
      _ <- repository.save(pendingPayment)
    yield id

  override def authorizePayment(id: PaymentId, authCode: AuthCode): Task[Unit] =
    for
      paymentOpt <- repository.findById(id)
      payment <- ZIO.fromOption(paymentOpt)
        .orElseFail(new RuntimeException(s"Payment not found: ${id.value}"))

      // Only Pending payments can be authorized
      pendingPayment <- payment match
        case p: PaymentState.Pending => ZIO.succeed(p)
        case other => ZIO.fail(
          new RuntimeException(s"Cannot authorize payment in state: ${other.getClass.getSimpleName}")
        )

      timestamp <- Clock.instant
      authorized <- ZIO.fromEither(
        PaymentTransitions.authorize(pendingPayment, authCode, timestamp)
      ).mapError(e => new RuntimeException(s"Authorization failed: $e"))

      _ <- repository.update(authorized)
    yield ()

  override def capturePayment(id: PaymentId, txId: TransactionId): Task[Unit] =
    for
      paymentOpt <- repository.findById(id)
      payment <- ZIO.fromOption(paymentOpt)
        .orElseFail(new RuntimeException(s"Payment not found: ${id.value}"))

      // Only Authorized payments can be captured
      authorizedPayment <- payment match
        case p: PaymentState.Authorized => ZIO.succeed(p)
        case other => ZIO.fail(
          new RuntimeException(s"Cannot capture payment in state: ${other.getClass.getSimpleName}")
        )

      timestamp <- Clock.instant
      captured <- ZIO.fromEither(
        PaymentTransitions.capture(authorizedPayment, txId, timestamp)
      ).mapError(e => new RuntimeException(s"Capture failed: $e"))

      _ <- repository.update(captured)
    yield ()

  override def failPayment(id: PaymentId, reason: FailureReason): Task[Unit] =
    for
      paymentOpt <- repository.findById(id)
      payment <- ZIO.fromOption(paymentOpt)
        .orElseFail(new RuntimeException(s"Payment not found: ${id.value}"))

      timestamp <- Clock.instant
      failed = PaymentTransitions.fail(payment, reason, timestamp)

      _ <- repository.update(failed)
    yield ()

  override def getPayment(id: PaymentId): Task[Option[PaymentState]] =
    repository.findById(id)

object InMemoryWorkflowEngine:
  /** ZLayer for dependency injection */
  val layer: ZLayer[PaymentRepository, Nothing, WorkflowEngine] =
    ZLayer.fromFunction((repo: PaymentRepository) => new InMemoryWorkflowEngine(repo))
