package uk.gov.moj.sjp.it.helper;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.util.concurrent.TimeUnit.SECONDS;
import static javax.ws.rs.core.Response.Status.ACCEPTED;
import static javax.ws.rs.core.Response.Status.OK;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.CoreMatchers.is;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.moj.sjp.it.pollingquery.CasePoller.pollUntilCaseByIdIsOk;
import static uk.gov.moj.sjp.it.util.HttpClientUtil.makeGetCall;
import static uk.gov.moj.sjp.it.util.HttpClientUtil.makePostCall;
import static uk.gov.moj.sjp.it.util.RestPollerWithDefaults.POLL_INTERVAL;

import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.sjp.event.session.CaseAssigned;

import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import javax.json.JsonObject;
import javax.ws.rs.core.Response;

import io.restassured.path.json.JsonPath;


public class AssignmentHelper {

    private static final long ASSIGNMENT_TIMEOUT_IN_SECONDS = 20L;
    private static final long ASSIGNMENT_RETRY_INTERVAL_IN_SECONDS = 1L;

    public static UUID requestCaseAssignmentAsync(final UUID sessionId, final UUID userId) {
        final String contentType = "application/vnd.sjp.assign-next-case+json";
        final String url = String.format("/sessions/%s", sessionId);
        return makePostCall(userId, url, contentType, "{}", ACCEPTED);
    }

    public static Optional<JsonEnvelope> requestCaseAssignmentAndWaitForEvent(final UUID sessionId, final UUID userId, final String expectedEvent) {
        return new EventListener()
                .subscribe(expectedEvent)
                .run(() -> requestCaseAssignmentAsync(sessionId, userId))
                .popEvent(expectedEvent);
    }

    public static Response getCaseAssignment(final UUID caseId, final UUID userId) {
        final String contentType = "application/vnd.sjp.query.case-assignment+json";
        final String url = String.format("/cases/%s/assignment", caseId);
        return makeGetCall(url, contentType, userId);
    }

    /**
     * The case may not be ready for decision yet when the assignment is first requested (it becomes ready
     * asynchronously, for example when the defendant response timer fires), in which case the assignment is
     * rejected with CASE_NOT_READY. So the assignment is requested again until the case is assigned to the user.
     */
    public static void requestCaseAssignmentAndConfirm(final UUID sessionId, final UUID userId, final UUID caseId) {
        requestCaseAssignmentAsync(sessionId, userId);
        await().pollInterval(ASSIGNMENT_RETRY_INTERVAL_IN_SECONDS, SECONDS)
                .atMost(ASSIGNMENT_TIMEOUT_IN_SECONDS, SECONDS)
                .until(() -> assignCaseToUserUnlessAlreadyAssigned(caseId, userId), is(true));
    }

    private static boolean assignCaseToUserUnlessAlreadyAssigned(final UUID caseId, final UUID userId) {
        final boolean caseAssignedToUser = isCaseAssignedToUser(caseId, userId);
        if (!caseAssignedToUser) {
            assignCaseToUser(caseId, userId, UUID.randomUUID(), ACCEPTED);
        }
        return caseAssignedToUser;
    }

    public static Optional<JsonEnvelope> requestCaseAssignment(final UUID sessionId, final UUID userId) {
        return requestCaseAssignmentAndWaitForEvent(sessionId, userId, CaseAssigned.EVENT_NAME);
    }

    public static boolean isCaseAssignedToUser(final UUID caseId, final UUID userId) {
        return Stream.of(getCaseAssignment(caseId, userId))
                .filter(response -> response.getStatus() == OK.getStatusCode())
                .map(response -> new JsonPath(response.readEntity(String.class)).getBoolean("assignedToMe"))
                .findFirst()
                .orElse(false);
    }

    public static boolean pollUntilCaseAssignedToUser(final UUID caseId, final UUID userId) {
        return await().pollInterval(POLL_INTERVAL).atMost(ASSIGNMENT_TIMEOUT_IN_SECONDS, SECONDS).until(() -> isCaseAssignedToUser(caseId, userId), is(true));
    }

    public static boolean pollUntilCaseNotAssignedToUser(final UUID caseId, final UUID userId) {
        return await().pollInterval(POLL_INTERVAL).atMost(ASSIGNMENT_TIMEOUT_IN_SECONDS, SECONDS).until(() -> isCaseAssignedToUser(caseId, userId), is(false));
    }

    public static void pollCaseUnassigned(final UUID caseId) {
        pollUntilCaseByIdIsOk(caseId, withJsonPath("$.assigned", is(false)));
    }

    public static UUID assignCaseToUser(final UUID caseId,
                                        final UUID assigneeId,
                                        final UUID callerId,
                                        final Response.Status expectedStatus) {
        final String contentType = "application/vnd.sjp.assign-case+json";
        final String url = String.format("/cases/%s", caseId);

        final JsonObject payload = createObjectBuilder()
                .add("userId", assigneeId.toString())
                .build();

        return makePostCall(callerId, url, contentType, payload.toString(), expectedStatus);
    }
}
