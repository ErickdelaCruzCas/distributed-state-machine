package io.statespace.domain

import io.statespace.domain.model.*
import org.scalacheck.{Arbitrary, Gen}
import java.time.Instant
import java.util.UUID

/** ScalaCheck generators for property-based testing */
object PaymentGenerators:

  val genPositiveMoney: Gen[Money] =
    Gen.chooseNum(0.01, 1000000.0).map(d => Money.unsafe(d))

  val genPaymentId: Gen[PaymentId] =
    Gen.uuid.map(PaymentId.apply)

  val genAuthCode: Gen[AuthCode] =
    Gen.alphaNumStr.suchThat(_.nonEmpty).map(s => AuthCode(s).toOption.get)

  val genTransactionId: Gen[TransactionId] =
    Gen.alphaNumStr.suchThat(_.nonEmpty).map(s => TransactionId(s).toOption.get)

  val genInstant: Gen[Instant] =
    Gen.const(Instant.now())

  val genPendingPayment: Gen[PaymentState.Pending] = for
    id     <- genPaymentId
    amount <- genPositiveMoney
    time   <- genInstant
  yield PaymentState.Pending(id, amount, time)

  val genAuthorizedPayment: Gen[PaymentState.Authorized] = for
    id       <- genPaymentId
    amount   <- genPositiveMoney
    authCode <- genAuthCode
    time     <- genInstant
  yield PaymentState.Authorized(id, amount, authCode, time)

  val genCapturedPayment: Gen[PaymentState.Captured] = for
    id     <- genPaymentId
    amount <- genPositiveMoney
    txId   <- genTransactionId
    time   <- genInstant
  yield PaymentState.Captured(id, amount, txId, time)

  val genFailureReason: Gen[FailureReason] =
    Gen.oneOf(
      FailureReason.InsufficientFunds,
      FailureReason.InvalidCard,
      FailureReason.FraudDetected,
      FailureReason.NetworkError
    )

  val genPaymentState: Gen[PaymentState] =
    Gen.oneOf(genPendingPayment, genAuthorizedPayment, genCapturedPayment)

  // Implicit Arbitrary instances for use with forAll
  given Arbitrary[Money]                   = Arbitrary(genPositiveMoney)
  given Arbitrary[PaymentId]               = Arbitrary(genPaymentId)
  given Arbitrary[AuthCode]                = Arbitrary(genAuthCode)
  given Arbitrary[TransactionId]           = Arbitrary(genTransactionId)
  given Arbitrary[PaymentState.Pending]    = Arbitrary(genPendingPayment)
  given Arbitrary[PaymentState.Authorized] = Arbitrary(genAuthorizedPayment)
  given Arbitrary[PaymentState.Captured]   = Arbitrary(genCapturedPayment)
  given Arbitrary[FailureReason]           = Arbitrary(genFailureReason)
