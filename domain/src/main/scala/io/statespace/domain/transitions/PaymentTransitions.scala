package io.statespace.domain.transitions

import io.statespace.domain.model.*
import java.time.Instant

/** Pure state transition functions
  *
  * All functions are:
  *   - Pure (no side effects)
  *   - Deterministic (same inputs → same output)
  *   - Type-safe (impossible states prevented by types)
  */
object PaymentTransitions:

  /** Authorize a pending payment
    *
    * @param state
    *   The pending payment state
    * @param authCode
    *   Authorization code from payment provider
    * @param timestamp
    *   When the authorization occurred
    * @return
    *   Either an error or the authorized state
    */
  def authorize(
      state: PaymentState.Pending,
      authCode: AuthCode,
      timestamp: Instant
  ): Either[PaymentError, PaymentState.Authorized] =
    Right(PaymentState.Authorized(state.id, state.amount, authCode, timestamp))

  /** Capture an authorized payment
    *
    * @param state
    *   The authorized payment state
    * @param txId
    *   Transaction ID from payment provider
    * @param timestamp
    *   When the capture occurred
    * @return
    *   Either an error or the captured state
    */
  def capture(
      state: PaymentState.Authorized,
      txId: TransactionId,
      timestamp: Instant
  ): Either[PaymentError, PaymentState.Captured] =
    Right(PaymentState.Captured(state.id, state.amount, txId, timestamp))

  /** Fail a payment with a reason
    *
    * Can fail from any state except already failed
    *
    * @param state
    *   The current payment state
    * @param reason
    *   Why the payment failed
    * @param timestamp
    *   When the failure occurred
    * @return
    *   The failed state
    */
  def fail(
      state: PaymentState,
      reason: FailureReason,
      timestamp: Instant
  ): PaymentState.Failed =
    PaymentState.Failed(state.paymentId, reason, timestamp)

  /** Refund a captured payment (compensation)
    *
    * @param state
    *   The captured payment state
    * @param timestamp
    *   When the refund occurred
    * @return
    *   Either an error or the failed state (with refund reason)
    */
  def refund(
      state: PaymentState.Captured,
      timestamp: Instant
  ): Either[PaymentError, PaymentState.Failed] =
    Right(PaymentState.Failed(state.id, FailureReason.NetworkError, timestamp)) // TODO: Add Refunded reason
