package io.statespace.workflow

import io.statespace.domain.model.*
import zio.*

/** Abstraction for workflow orchestration
  *
  * This trait defines the interface for executing payment workflows. Implementations can vary:
  *   - InMemoryWorkflowEngine: Simple in-process executor (Phase 1.3)
  *   - TemporalWorkflowEngine: Distributed executor using Temporal.io (Phase 1.6)
  *
  * Design principle: Keep domain logic pure, isolate orchestration concerns
  */
trait WorkflowEngine:

  /** Initiate a new payment workflow
    *
    * Creates a new payment in Pending state
    *
    * @param amount
    *   The payment amount (must be positive)
    * @return
    *   The newly created payment ID
    */
  def initiatePayment(amount: Money): Task[PaymentId]

  /** Authorize a pending payment
    *
    * Transitions payment from Pending → Authorized
    *
    * @param id
    *   The payment ID
    * @param authCode
    *   Authorization code from payment provider (e.g., Stripe)
    * @return
    *   Unit on success
    */
  def authorizePayment(id: PaymentId, authCode: AuthCode): Task[Unit]

  /** Capture an authorized payment
    *
    * Transitions payment from Authorized → Captured (final state, money transferred)
    *
    * @param id
    *   The payment ID
    * @param txId
    *   Transaction ID from payment provider
    * @return
    *   Unit on success
    */
  def capturePayment(id: PaymentId, txId: TransactionId): Task[Unit]

  /** Fail a payment with a reason
    *
    * Transitions payment from any state → Failed
    *
    * @param id
    *   The payment ID
    * @param reason
    *   Why the payment failed
    * @return
    *   Unit on success
    */
  def failPayment(id: PaymentId, reason: FailureReason): Task[Unit]

  /** Get current payment state
    *
    * @param id
    *   The payment ID
    * @return
    *   The current payment state, or None if not found
    */
  def getPayment(id: PaymentId): Task[Option[PaymentState]]
