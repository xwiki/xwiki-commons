/*
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package org.xwiki.job.internal;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.job.DefaultJobStatus;
import org.xwiki.job.DefaultRequest;
import org.xwiki.job.Job;
import org.xwiki.job.event.status.JobStatus;
import org.xwiki.job.event.status.QuestionAskedEvent;
import org.xwiki.logging.LoggerManager;
import org.xwiki.observation.ObservationManager;
import org.xwiki.observation.event.AbstractCancelableEvent;
import org.xwiki.observation.event.CancelableEvent;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DefaultJobQuestionManager}.
 *
 * @version $Id$
 */
@ComponentTest
class DefaultJobQuestionManagerTest
{
    private static final String QUESTION = "Delete?";

    private static final String NO_ANSWER = "No answer received.";

    @InjectMockComponents
    private DefaultJobQuestionManager questionManager;

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    private final ObservationManager observationManager = mock();

    private final CancelableEvent event = new AbstractCancelableEvent()
    {
    };

    private DefaultJobStatus<DefaultRequest> jobStatus;

    private Job job = mock();

    @BeforeEach
    void beforeEach()
    {
        this.jobStatus = new DefaultJobStatus<>("type", new DefaultRequest(), null, this.observationManager,
            mock(LoggerManager.class));
        when(this.job.getStatus()).thenReturn(this.jobStatus);
    }

    @AfterEach
    void afterEach()
    {
        // Never leak an interrupt status into the next tests, even when a test fails before clearing it.
        Thread.interrupted();
    }

    /**
     * Makes the user answer the question as soon as it is asked, running {@code whileAnswering} first.
     */
    private void answerWith(Runnable whileAnswering)
    {
        doAnswer(invocation -> {
            whileAnswering.run();
            ((QuestionAskedEvent) invocation.getArgument(0)).answered();
            return null;
        }).when(this.observationManager).notify(any(QuestionAskedEvent.class), any());
    }

    @Test
    void answered()
    {
        answerWith(() -> { });

        this.questionManager.askOrCancel(this.job, QUESTION, Duration.ofMinutes(5), this.event, NO_ANSWER);

        assertFalse(this.event.isCanceled());
        assertFalse(this.jobStatus.isCanceled());
        assertNull(this.jobStatus.getQuestion());
    }

    @Test
    void noAnswerBeforeTheTimeout()
    {
        this.questionManager.askOrCancel(this.job, QUESTION, Duration.ofNanos(1), this.event, NO_ANSWER);

        assertTrue(this.event.isCanceled());
        assertEquals(NO_ANSWER, this.event.getReason());
        assertTrue(this.jobStatus.isCanceled());
        assertEquals(NO_ANSWER, this.logCapture.getMessage(0));
    }

    @Test
    void noAnswerBeforeTheTimeoutWithTheDefaultMessage()
    {
        String defaultMessage = "The question has been asked, however no answer has been received.";

        this.questionManager.askOrCancel(this.job, QUESTION, Duration.ofNanos(1), this.event);

        assertTrue(this.event.isCanceled());
        assertEquals(defaultMessage, this.event.getReason());
        assertTrue(this.jobStatus.isCanceled());
        assertEquals(defaultMessage, this.logCapture.getMessage(0));
    }

    @Test
    void interrupted()
    {
        Thread.currentThread().interrupt();

        this.questionManager.askOrCancel(this.job, QUESTION, Duration.ofMinutes(5), this.event, NO_ANSWER);

        assertTrue(Thread.currentThread().isInterrupted());
        assertTrue(this.event.isCanceled());
        assertEquals("Question has been interrupted.", this.event.getReason());
        assertTrue(this.jobStatus.isCanceled());
        assertEquals("Question has been interrupted.", this.logCapture.getMessage(0));
    }

    @Test
    void jobCanceledWhileAnswering()
    {
        answerWith(this.jobStatus::cancel);

        this.questionManager.askOrCancel(this.job, QUESTION, Duration.ofMinutes(5), this.event, NO_ANSWER);

        assertTrue(this.event.isCanceled());
    }

    @Test
    void eventCanceledWhileAnswering()
    {
        answerWith(this.event::cancel);

        this.questionManager.askOrCancel(this.job, QUESTION, Duration.ofMinutes(5), this.event, NO_ANSWER);

        assertTrue(this.jobStatus.isCanceled());
    }

    @Test
    void notCancelableJobStatus() throws Exception
    {
        JobStatus status = mock();
        when(this.job.getStatus()).thenReturn(status);

        this.questionManager.askOrCancel(this.job, QUESTION, Duration.ofMinutes(5), this.event, NO_ANSWER);

        // In nanoseconds, so that a sub-millisecond timeout isn't truncated to 0.
        verify(status).ask(QUESTION, Duration.ofMinutes(5).toNanos(), TimeUnit.NANOSECONDS);
        assertTrue(this.event.isCanceled());
        assertEquals(NO_ANSWER, this.logCapture.getMessage(0));
    }

    @Test
    void timeoutTooLongForNanoseconds() throws Exception
    {
        JobStatus status = mock();
        when(this.job.getStatus()).thenReturn(status);

        this.questionManager.askOrCancel(this.job, QUESTION, Duration.ofDays(Long.MAX_VALUE / 86400), this.event,
            NO_ANSWER);

        verify(status).ask(QUESTION, Long.MAX_VALUE, TimeUnit.NANOSECONDS);
        assertTrue(this.event.isCanceled());
        assertEquals(NO_ANSWER, this.logCapture.getMessage(0));
    }
}
