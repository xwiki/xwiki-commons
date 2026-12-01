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

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.job.Job;
import org.xwiki.job.JobQuestionManager;
import org.xwiki.job.event.status.CancelableJobStatus;
import org.xwiki.job.event.status.JobStatus;
import org.xwiki.observation.event.CancelableEvent;

/**
 * Default implementation of {@link JobQuestionManager}.
 *
 * @version $Id$
 * @since 19.0.0RC1
 */
@Component
@Singleton
public class DefaultJobQuestionManager implements JobQuestionManager
{
    private static final String INTERRUPTED_MESSAGE = "Question has been interrupted.";

    @Inject
    private Logger logger;

    @Override
    public void askOrCancel(Job job, Object question, Duration timeout, CancelableEvent event,
        String noAnswerMessage)
    {
        JobStatus jobStatus = job.getStatus();

        try {
            // Nanoseconds, so that a sub-millisecond timeout isn't truncated to 0. Unlike Duration#toNanos(), the
            // conversion saturates instead of throwing for a very long timeout, which would let the event go on.
            if (!jobStatus.ask(question, TimeUnit.NANOSECONDS.convert(timeout), TimeUnit.NANOSECONDS)) {
                // Without any answer, the operation must not go on.
                this.logger.warn(noAnswerMessage);
                event.cancel(noAnswerMessage);
            }
        } catch (InterruptedException e) {
            this.logger.warn(INTERRUPTED_MESSAGE);
            event.cancel(INTERRUPTED_MESSAGE);
            Thread.currentThread().interrupt();
        }

        // The user may have canceled the job while answering, and the event may have been canceled above or by the
        // question's answer: keep both consistent.
        if (jobStatus instanceof CancelableJobStatus cancelableJobStatus) {
            if (cancelableJobStatus.isCanceled()) {
                event.cancel();
            }
            if (event.isCanceled()) {
                cancelableJobStatus.cancel();
            }
        }
    }
}
