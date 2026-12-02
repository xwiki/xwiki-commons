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
package org.xwiki.job;

import java.time.Duration;

import org.xwiki.component.annotation.Role;
import org.xwiki.observation.event.CancelableEvent;
import org.xwiki.stability.Unstable;

/**
 * Helps to ask a question to the user of a job.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Role
@Unstable
public interface JobQuestionManager
{
    /**
     * Ask a question to the user of the passed job from a listener of a cancelable event, and cancel the event when no
     * answer is received before the timeout expires or when the wait is interrupted (the thread's interrupt status is
     * then restored). Whatever the answer, the event and the job status are kept consistent: when one of them ends up
     * canceled, the other one is canceled too (if the job status is a
     * {@link org.xwiki.job.event.status.CancelableJobStatus}). The question is asked even when the event is already
     * canceled: the caller decides whether to ask in that case.
     *
     * @param job the job asking the question
     * @param question the question to ask, as a Java bean
     * @param timeout how long to wait for an answer, not {@code null}; a zero or negative timeout cancels the event
     *            unless the question is answered at once
     * @param event the cancelable event being handled, canceled when no answer is received
     * @param noAnswerMessage the message logged as a warning, and used as the reason to cancel the event, when no
     *            answer is received before the timeout expires
     */
    void askOrCancel(Job job, Object question, Duration timeout, CancelableEvent event, String noAnswerMessage);

    /**
     * Ask a question to the user of the passed job from a listener of a cancelable event, and cancel the event when no
     * answer is received, logging a generic message: see
     * {@link #askOrCancel(Job, Object, Duration, CancelableEvent, String)}, which this method calls with the message
     * {@code "The question has been asked, however no answer has been received."}.
     *
     * @param job the job asking the question
     * @param question the question to ask, as a Java bean
     * @param timeout how long to wait for an answer, not {@code null}; a zero or negative timeout cancels the event
     *            unless the question is answered at once
     * @param event the cancelable event being handled, canceled when no answer is received
     */
    default void askOrCancel(Job job, Object question, Duration timeout, CancelableEvent event)
    {
        askOrCancel(job, question, timeout, event, "The question has been asked, however no answer has been received.");
    }
}
