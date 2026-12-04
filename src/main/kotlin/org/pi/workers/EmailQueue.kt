package org.pi.workers

import jakarta.annotation.PreDestroy
import jakarta.inject.Singleton
import org.pi.service.EmailService
import org.pi.utils.entities.Email
import org.slf4j.LoggerFactory
import java.util.concurrent.LinkedBlockingQueue
import jakarta.transaction.TransactionSynchronizationRegistry
import jakarta.transaction.Synchronization
import jakarta.transaction.Status

@Singleton
class EmailQueue(
    private val service: EmailService,
    private val transactions: TransactionSynchronizationRegistry,
) {
    private val queue = LinkedBlockingQueue<Email>()
    private val logger = LoggerFactory.getLogger(javaClass)
    private val worker = Thread({
        while (!Thread.currentThread().isInterrupted) {
            try {
                service.publish(queue.take())
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (e: Exception) {
                logger.error("Falha no envio de e-mail", e)
            }
        }
    }, "email-worker").apply { isDaemon = true; start() }

    fun push(email: Email) {
        if (transactions.transactionStatus == Status.STATUS_ACTIVE) {
            transactions.registerInterposedSynchronization(object : Synchronization {
                override fun beforeCompletion() {}
                override fun afterCompletion(status: Int) {
                    if (status == Status.STATUS_COMMITTED) queue.offer(email)
                }
            })
        } else queue.put(email)
    }

    @PreDestroy
    fun close() {
        worker.interrupt()
    }
}
