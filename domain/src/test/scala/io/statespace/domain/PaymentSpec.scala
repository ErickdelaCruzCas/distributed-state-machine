package io.statespace.domain

import zio.test.*
import zio.test.Assertion.*
import io.statespace.domain.model.*
import io.statespace.domain.transitions.*
import java.time.Instant

object PaymentSpec extends ZIOSpecDefault:

  def spec = suite("PaymentTransitions")(
    // Example-based tests
    suite("Example-based tests")(
      test("authorize pending payment succeeds") {
        val amount                        = Money.unsafe(100.00)
        val pending: PaymentState.Pending = PaymentState.Pending(PaymentId.random(), amount, Instant.now())
        val authCode                      = AuthCode("auth-123").toOption.get

        val result = PaymentTransitions.authorize(pending, authCode, Instant.now())

        assertTrue(result.isRight) &&
        assertTrue(result.toOption.get.amount == pending.amount)
      },
      test("capture authorized payment succeeds") {
        val amount = Money.unsafe(100.00)
        val authorized: PaymentState.Authorized = PaymentState.Authorized(
          PaymentId.random(),
          amount,
          AuthCode("auth-123").toOption.get,
          Instant.now()
        )
        val txId = TransactionId("tx-456").toOption.get

        val result = PaymentTransitions.capture(authorized, txId, Instant.now())

        assertTrue(result.isRight) &&
        assertTrue(result.toOption.get.amount == authorized.amount)
      },
      test("fail payment from any state") {
        val pending: PaymentState.Pending = PaymentState.Pending(PaymentId.random(), Money.unsafe(100), Instant.now())

        val result = PaymentTransitions.fail(pending, FailureReason.FraudDetected, Instant.now())

        assertTrue(result.id == pending.id) &&
        assertTrue(result.reason == FailureReason.FraudDetected)
      },
      test("refund captured payment") {
        val captured: PaymentState.Captured = PaymentState.Captured(
          PaymentId.random(),
          Money.unsafe(100),
          TransactionId("tx-123").toOption.get,
          Instant.now()
        )

        val result = PaymentTransitions.refund(captured, Instant.now())

        assertTrue(result.isRight) &&
        assertTrue(result.toOption.get.id == captured.id)
      },
      test("Money validation rejects negative amounts") {
        val result = Money.apply(BigDecimal(-100))

        assertTrue(result.isLeft)
      },
      test("Money validation rejects zero") {
        val result = Money.apply(BigDecimal(0))

        assertTrue(result.isLeft)
      },
      test("AuthCode validation rejects empty string") {
        val result = AuthCode.apply("")

        assertTrue(result.isLeft)
      }
    ),
    // Property-based tests using ZIO Test Gens
    suite("Property-based tests")(
      test("authorizing any pending payment always succeeds") {
        check(Gen.double(0.01, 1000000.0), Gen.alphaNumericString) { (amount, code) =>
          val nonEmptyCode = if (code.isEmpty) "test" else code
          val pending: PaymentState.Pending =
            PaymentState.Pending(PaymentId.random(), Money.unsafe(amount), Instant.now())
          val authCode = AuthCode(nonEmptyCode).toOption.get

          val result = PaymentTransitions.authorize(pending, authCode, Instant.now())
          assertTrue(result.isRight)
        }
      },
      test("captured payment has same amount as pending") {
        check(Gen.double(0.01, 1000000.0), Gen.alphaNumericString, Gen.alphaNumericString) { (amount, authStr, txStr) =>
          val nonEmptyAuth = if (authStr.isEmpty) "auth" else authStr
          val nonEmptyTx   = if (txStr.isEmpty) "tx" else txStr

          val pending: PaymentState.Pending =
            PaymentState.Pending(PaymentId.random(), Money.unsafe(amount), Instant.now())
          val authCode = AuthCode(nonEmptyAuth).toOption.get
          val txId     = TransactionId(nonEmptyTx).toOption.get

          val authorized = PaymentTransitions.authorize(pending, authCode, Instant.now()).toOption.get
          val captured   = PaymentTransitions.capture(authorized, txId, Instant.now()).toOption.get

          assertTrue(captured.amount == pending.amount)
        }
      },
      test("payment id is preserved through all transitions") {
        check(Gen.double(0.01, 1000000.0), Gen.alphaNumericString, Gen.alphaNumericString) { (amount, authStr, txStr) =>
          val nonEmptyAuth = if (authStr.isEmpty) "auth" else authStr
          val nonEmptyTx   = if (txStr.isEmpty) "tx" else txStr

          val id                            = PaymentId.random()
          val pending: PaymentState.Pending = PaymentState.Pending(id, Money.unsafe(amount), Instant.now())
          val authCode                      = AuthCode(nonEmptyAuth).toOption.get
          val txId                          = TransactionId(nonEmptyTx).toOption.get

          val authorized = PaymentTransitions.authorize(pending, authCode, Instant.now()).toOption.get
          val captured   = PaymentTransitions.capture(authorized, txId, Instant.now()).toOption.get

          assertTrue(
            pending.id == authorized.id &&
              authorized.id == captured.id
          )
        }
      },
      test("Money addition is commutative") {
        check(Gen.double(0.01, 1000000.0), Gen.double(0.01, 1000000.0)) { (a, b) =>
          val moneyA = Money.unsafe(a)
          val moneyB = Money.unsafe(b)
          assertTrue((moneyA + moneyB).value == (moneyB + moneyA).value)
        }
      },
      test("Money addition is associative") {
        check(Gen.double(0.01, 100000.0), Gen.double(0.01, 100000.0), Gen.double(0.01, 100000.0)) { (a, b, c) =>
          val moneyA = Money.unsafe(a)
          val moneyB = Money.unsafe(b)
          val moneyC = Money.unsafe(c)
          assertTrue(((moneyA + moneyB) + moneyC).value == (moneyA + (moneyB + moneyC)).value)
        }
      },
      test("failing from any state preserves payment id") {
        check(Gen.double(0.01, 1000000.0)) { amount =>
          val id                            = PaymentId.random()
          val pending: PaymentState.Pending = PaymentState.Pending(id, Money.unsafe(amount), Instant.now())
          val failed = PaymentTransitions.fail(pending, FailureReason.NetworkError, Instant.now())

          assertTrue(failed.id == id)
        }
      },
      test("all positive amounts are valid Money") {
        check(Gen.double(0.01, 1000000.0)) { amount =>
          val result = Money.apply(BigDecimal(amount))
          assertTrue(result.isRight)
        }
      },
      test("all non-empty strings are valid AuthCodes") {
        check(Gen.alphaNumericString) { code =>
          val nonEmpty = if (code.isEmpty) "test" else code
          val result   = AuthCode.apply(nonEmpty)
          assertTrue(result.isRight)
        }
      }
    )
  )
