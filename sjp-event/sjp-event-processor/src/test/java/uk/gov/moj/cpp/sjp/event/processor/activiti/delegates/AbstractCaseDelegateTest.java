package uk.gov.moj.cpp.sjp.event.processor.activiti.delegates;

import static java.time.ZoneOffset.UTC;
import uk.gov.justice.services.common.util.Clock;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.Metadata;
import uk.gov.justice.services.test.utils.common.helper.StoppedClock;

import java.time.ZonedDateTime;
import java.util.UUID;

import org.activiti.engine.delegate.DelegateExecution;
import org.mockito.Mock;
import org.mockito.Spy;

public abstract class AbstractCaseDelegateTest {

    protected UUID caseId;

    protected Metadata metadata;

    @Mock
    protected Sender sender;

    @Mock
    protected DelegateExecution delegateExecution;

    @Spy
    protected Clock clock = new StoppedClock(ZonedDateTime.now(UTC));

}
