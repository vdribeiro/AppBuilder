package com.app.builder.core.telemetry

import kotlin.test.Test
import kotlin.test.assertEquals
import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.app.builder.test.TestCase
import org.slf4j.LoggerFactory

class ServerLoggerTest: TestCase() {

    /** Verifies that [ServerLogger] logs info and feedback at the info level and errors at the error level, each prefixed with its tag. */
    @Test
    fun logsEachMessageWithItsLevelAndPrefix() = runUnitTest {
        val events = captureEvents {
            ServerLogger.info(tag = "Tag", message = "information")
            ServerLogger.error(tag = "Tag", message = "failure", throwable = null)
            ServerLogger.feedback(message = "opinion")
        }

        assertEquals(
            expected = listOf(
                Level.INFO to "[Tag]: information",
                Level.ERROR to "[Tag]: failure",
                Level.INFO to "[FEEDBACK]: opinion"
            ),
            actual = events.map { it.level to it.formattedMessage }
        )
    }

    /**
     * Records the events logged by the [ServerLogger] logger while [block] runs.
     *
     * @param block The code that logs.
     * @return The events logged while [block] ran, in order.
     */
    private fun captureEvents(block: () -> Unit): List<ILoggingEvent> {
        val logger = LoggerFactory.getLogger("ServerTelemetry") as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        logger.addAppender(appender)
        try {
            block()
        } finally {
            logger.detachAppender(appender)
            appender.stop()
        }
        return appender.list.toList()
    }
}
