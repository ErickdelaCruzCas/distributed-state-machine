package io.statespace.persistence.repository

import io.statespace.domain.model.*
import zio.*
import java.time.Instant

/** Repository interface for Payment persistence
  *
  * Abstract interface - implementations can use PostgreSQL, in-memory, etc.
  * Phase 1: Simple CRUD operations
  * Phase 2: Will migrate to event sourcing
  */
trait PaymentRepository:

  /** Save a new payment (insert)
    *
    * @param payment The payment state to save
    * @return Unit on success, error on failure
    */
  def save(payment: PaymentState): Task[Unit]

  /** Find a payment by ID
    *
    * @param id The payment ID to search for
    * @return Some(payment) if found, None otherwise
    */
  def findById(id: PaymentId): Task[Option[PaymentState]]

  /** Update an existing payment
    *
    * @param payment The updated payment state
    * @return Unit on success, error on failure
    */
  def update(payment: PaymentState): Task[Unit]

  /** List all payments (for testing/debugging)
    *
    * @return List of all payments
    */
  def listAll(): Task[List[PaymentState]]

  /** Delete a payment by ID (for testing)
    *
    * @param id The payment ID to delete
    * @return Unit on success, error on failure
    */
  def delete(id: PaymentId): Task[Unit]

object PaymentRepository:
  /** ZIO accessor for PaymentRepository service */
  def save(payment: PaymentState): ZIO[PaymentRepository, Throwable, Unit] =
    ZIO.serviceWithZIO[PaymentRepository](_.save(payment))

  def findById(id: PaymentId): ZIO[PaymentRepository, Throwable, Option[PaymentState]] =
    ZIO.serviceWithZIO[PaymentRepository](_.findById(id))

  def update(payment: PaymentState): ZIO[PaymentRepository, Throwable, Unit] =
    ZIO.serviceWithZIO[PaymentRepository](_.update(payment))

  def listAll(): ZIO[PaymentRepository, Throwable, List[PaymentState]] =
    ZIO.serviceWithZIO[PaymentRepository](_.listAll())

  def delete(id: PaymentId): ZIO[PaymentRepository, Throwable, Unit] =
    ZIO.serviceWithZIO[PaymentRepository](_.delete(id))
