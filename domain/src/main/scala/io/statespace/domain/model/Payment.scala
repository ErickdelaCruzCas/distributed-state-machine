package io.statespace.domain.model

import io.github.iltotore.iron.*
import io.github.iltotore.iron.constraint.numeric.*
import io.github.iltotore.iron.constraint.collection.*
import java.time.Instant
import java.util.UUID

// Refined types for compile-time validation
type PositiveDecimal = BigDecimal :| Positive
type NonEmptyString  = String :| MinLength[1]

// Value objects with refined types

opaque type PaymentId = UUID
object PaymentId:
  def apply(uuid: UUID): PaymentId          = uuid
  def random(): PaymentId                   = UUID.randomUUID()
  extension (id: PaymentId) def value: UUID = id

opaque type Money = PositiveDecimal
object Money:
  // Smart constructor with validation
  def apply(amount: BigDecimal): Either[String, Money] =
    amount.refineEither[Positive].left.map(_ => s"Amount must be positive, got: $amount")

  // Unsafe constructor for compile-time known values (tests)
  def unsafe(amount: Double): Money =
    BigDecimal(amount).asInstanceOf[Money]

  extension (m: Money)
    def value: BigDecimal         = m
    def +(other: Money): Money    = (m.value + other.value).asInstanceOf[Money]
    def *(factor: Double): Money  = (m.value * factor).asInstanceOf[Money]
    def >=(other: Money): Boolean = m.value >= other.value
    def <=(other: Money): Boolean = m.value <= other.value

opaque type AuthCode = NonEmptyString
object AuthCode:
  def apply(value: String): Either[String, AuthCode] =
    value.refineEither[MinLength[1]].left.map(_ => "AuthCode cannot be empty")

  extension (code: AuthCode) def value: String = code

opaque type TransactionId = NonEmptyString
object TransactionId:
  def apply(value: String): Either[String, TransactionId] =
    value.refineEither[MinLength[1]].left.map(_ => "TransactionId cannot be empty")

  extension (id: TransactionId) def value: String = id

// Payment states (Scala 3 enum)
enum PaymentState:
  case Pending(id: PaymentId, amount: Money, createdAt: Instant)
  case Authorized(id: PaymentId, amount: Money, authCode: AuthCode, authorizedAt: Instant)
  case Captured(id: PaymentId, amount: Money, txId: TransactionId, capturedAt: Instant)
  case Failed(id: PaymentId, reason: FailureReason, failedAt: Instant)

  // Extractors for common fields
  def paymentId: PaymentId = this match
    case Pending(id, _, _)       => id
    case Authorized(id, _, _, _) => id
    case Captured(id, _, _, _)   => id
    case Failed(id, _, _)        => id

  def paymentAmount: Option[Money] = this match
    case Pending(_, amount, _)       => Some(amount)
    case Authorized(_, amount, _, _) => Some(amount)
    case Captured(_, amount, _, _)   => Some(amount)
    case Failed(_, _, _)             => None

// Business failure reasons
enum FailureReason:
  case InsufficientFunds
  case InvalidCard
  case FraudDetected
  case NetworkError

// Domain errors (Scala 3 enum)
enum PaymentError:
  case InvalidAmount(amount: BigDecimal)
  case InvalidTransition(from: String, to: String)
  case PaymentNotFound(id: PaymentId)
  case InvalidAuthCode(code: String)
  case InvalidTransactionId(id: String)

// Type aliases using Scala 3 union types
type DomainError     = PaymentError
type ValidationError = PaymentError.InvalidAmount | PaymentError.InvalidAuthCode | PaymentError.InvalidTransactionId
