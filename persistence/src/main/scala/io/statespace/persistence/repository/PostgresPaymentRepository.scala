package io.statespace.persistence.repository

import io.statespace.domain.model.*
import zio.*
import zio.jdbc.*
import java.sql.ResultSet
import java.time.Instant
import java.util.UUID

/** PostgreSQL implementation of PaymentRepository
  *
  * Uses ZIO-JDBC for database access
  * Phase 1: Simple CRUD with state VARCHAR field
  * Phase 2: Will migrate to event sourcing
  */
final class PostgresPaymentRepository(connectionPool: ZConnectionPool) extends PaymentRepository:

  /** Save a new payment to the database */
  override def save(payment: PaymentState): Task[Unit] =
    val (state, amount, authCode, txId, failureReason, createdAt, authorizedAt, capturedAt, failedAt) =
      extractPaymentFields(payment)

    val query = sql"""
      INSERT INTO payments (
        id, state, amount,
        auth_code, transaction_id, failure_reason,
        created_at, authorized_at, captured_at, failed_at
      ) VALUES (
        ${payment.paymentId.value}, $state, ${amount.value},
        $authCode, $txId, $failureReason,
        $createdAt, $authorizedAt, $capturedAt, $failedAt
      )
    """.insert

    transaction(query)
      .provideEnvironment(ZEnvironment(connectionPool))
      .unit

  /** Find a payment by ID */
  override def findById(id: PaymentId): Task[Option[PaymentState]] =
    val query = sql"""
      SELECT id, state, amount,
             auth_code, transaction_id, failure_reason,
             created_at, authorized_at, captured_at, failed_at
      FROM payments
      WHERE id = ${id.value}
    """.query[PaymentRow]

    transaction(query.selectOne)
      .map(_.map(rowToPaymentState))
      .provideEnvironment(ZEnvironment(connectionPool))

  /** Update an existing payment */
  override def update(payment: PaymentState): Task[Unit] =
    val (state, amount, authCode, txId, failureReason, createdAt, authorizedAt, capturedAt, failedAt) =
      extractPaymentFields(payment)

    val query = sql"""
      UPDATE payments
      SET state = $state,
          amount = ${amount.value},
          auth_code = $authCode,
          transaction_id = $txId,
          failure_reason = $failureReason,
          authorized_at = $authorizedAt,
          captured_at = $capturedAt,
          failed_at = $failedAt
      WHERE id = ${payment.paymentId.value}
    """.update

    transaction(query)
      .provideEnvironment(ZEnvironment(connectionPool))
      .unit

  /** List all payments */
  override def listAll(): Task[List[PaymentState]] =
    val query = sql"""
      SELECT id, state, amount,
             auth_code, transaction_id, failure_reason,
             created_at, authorized_at, captured_at, failed_at
      FROM payments
      ORDER BY created_at DESC
    """.query[PaymentRow]

    transaction(query.selectAll)
      .map(_.map(rowToPaymentState).toList)
      .provideEnvironment(ZEnvironment(connectionPool))

  /** Delete a payment (for testing) */
  override def delete(id: PaymentId): Task[Unit] =
    val query = sql"""
      DELETE FROM payments WHERE id = ${id.value}
    """.delete

    transaction(query)
      .provideEnvironment(ZEnvironment(connectionPool))
      .unit

  // Helper: Extract fields from PaymentState ADT for SQL insertion
  private def extractPaymentFields(payment: PaymentState): (
      String,           // state
      Money,            // amount
      Option[String],   // auth_code
      Option[String],   // transaction_id
      Option[String],   // failure_reason
      Instant,          // created_at
      Option[Instant],  // authorized_at
      Option[Instant],  // captured_at
      Option[Instant]   // failed_at
  ) =
    payment match
      case PaymentState.Pending(id, amount, createdAt) =>
        ("Pending", amount, None, None, None, createdAt, None, None, None)

      case PaymentState.Authorized(id, amount, authCode, authorizedAt) =>
        ("Authorized", amount, Some(authCode.value), None, None, authorizedAt, Some(authorizedAt), None, None)

      case PaymentState.Captured(id, amount, txId, capturedAt) =>
        ("Captured", amount, None, Some(txId.value), None, capturedAt, None, Some(capturedAt), None)

      case PaymentState.Failed(id, reason, failedAt) =>
        val reasonStr = reason match
          case FailureReason.InsufficientFunds => "InsufficientFunds"
          case FailureReason.InvalidCard       => "InvalidCard"
          case FailureReason.FraudDetected     => "FraudDetected"
          case FailureReason.NetworkError      => "NetworkError"

        ("Failed", Money.unsafe(0.0), None, None, Some(reasonStr), failedAt, None, None, Some(failedAt))

  // Helper: Convert database row to PaymentState ADT
  private def rowToPaymentState(row: PaymentRow): PaymentState =
    val id = PaymentId(row.id)

    row.state match
      case "Pending" =>
        PaymentState.Pending(id, row.amount, row.createdAt)

      case "Authorized" =>
        val authCode = AuthCode(row.authCode.get).toOption.get
        PaymentState.Authorized(id, row.amount, authCode, row.authorizedAt.get)

      case "Captured" =>
        val txId = TransactionId(row.transactionId.get).toOption.get
        PaymentState.Captured(id, row.amount, txId, row.capturedAt.get)

      case "Failed" =>
        val reason = row.failureReason.get match
          case "InsufficientFunds" => FailureReason.InsufficientFunds
          case "InvalidCard"       => FailureReason.InvalidCard
          case "FraudDetected"     => FailureReason.FraudDetected
          case "NetworkError"      => FailureReason.NetworkError
          case _                   => FailureReason.NetworkError // fallback

        PaymentState.Failed(id, reason, row.failedAt.get)

      case unknown =>
        throw new IllegalStateException(s"Unknown payment state: $unknown")

// Case class for JDBC mapping
private case class PaymentRow(
    id: UUID,
    state: String,
    amount: Money,
    authCode: Option[String],
    transactionId: Option[String],
    failureReason: Option[String],
    createdAt: Instant,
    authorizedAt: Option[Instant],
    capturedAt: Option[Instant],
    failedAt: Option[Instant]
)

private object PaymentRow:
  // JDBC ResultSet decoder for PaymentRow
  given JdbcDecoder[PaymentRow] = JdbcDecoder[
    (
        UUID,
        String,
        BigDecimal,
        Option[String],
        Option[String],
        Option[String],
        Instant,
        Option[Instant],
        Option[Instant],
        Option[Instant]
    )
  ].map { case (id, state, amount, authCode, txId, failureReason, createdAt, authorizedAt, capturedAt, failedAt) =>
    PaymentRow(
      id,
      state,
      Money.unsafe(amount.toDouble),
      authCode,
      txId,
      failureReason,
      createdAt,
      authorizedAt,
      capturedAt,
      failedAt
    )
  }

object PostgresPaymentRepository:
  /** ZLayer for PostgresPaymentRepository */
  val layer: ZLayer[ZConnectionPool, Nothing, PaymentRepository] =
    ZLayer.fromFunction(new PostgresPaymentRepository(_))
