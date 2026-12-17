// Polls sjp's viewstore until the event listener has processed the command sent just before, then records the lag:
// the time from the command's 202 response until its result is in the viewstore. The lags go to the custom metrics
// (see the Metrics Collection thread group); the sampler's own time is the poll time.
// The sampler's parameter names the check below. A check that follows another poll measures from the last command.
import org.apache.jmeter.protocol.http.sampler.HTTPSampleResult
import org.apache.jmeter.protocol.jdbc.config.DataSourceElement

final Map<String, Map> viewStoreChecks = [
        caseCreated            : [sql      : 'SELECT count(*) FROM case_details WHERE id = ?::uuid',
                                  variables: ['caseId'], expectedCount: 1],
        caseReadyForDecision   : [sql      : 'SELECT count(*) FROM ready_cases WHERE case_id = ?::uuid',
                                  variables: ['caseId'], expectedCount: 1],
        defendantDetailsUpdated: [sql      : 'SELECT count(*) FROM defendant WHERE case_id = ?::uuid AND email = ?',
                                  variables: ['caseId', 'defendantEmail'], expectedCount: 1],
        pleasRecorded          : [sql      : '''SELECT count(*) FROM offence o JOIN defendant d ON d.id = o.defendant_id
                                                WHERE d.case_id = ?::uuid AND o.plea = ?''',
                                  variables: ['caseId', 'pleaType'], expectedCount: 2],
        sessionStarted         : [sql      : 'SELECT count(*) FROM session WHERE id = ?::uuid AND started_at IS NOT NULL',
                                  variables: ['sessionId'], expectedCount: 1],
        caseAssigned           : [sql      : 'SELECT count(*) FROM case_details WHERE id = ?::uuid AND assignee_id = ?::uuid',
                                  variables: ['caseId', 'legalAdviserId'], expectedCount: 1],
        caseCompleted          : [sql      : '''SELECT count(*) FROM case_details c WHERE c.id = ?::uuid AND c.completed = true
                                                AND EXISTS (SELECT 1 FROM case_decision d WHERE d.case_id = c.id)''',
                                  variables: ['caseId'], expectedCount: 1],
        sessionEnded           : [sql      : 'SELECT count(*) FROM session WHERE id = ?::uuid AND ended_at IS NOT NULL',
                                  variables: ['sessionId'], expectedCount: 1]
]

final String checkName = Parameters.trim()
final Map check = viewStoreChecks[checkName]
if (check == null) {
    throw new IllegalArgumentException("Unknown viewstore check '${checkName}', expected one of ${viewStoreChecks.keySet()}")
}

if (prev instanceof HTTPSampleResult) {
    vars.put('commandAcceptedAt', String.valueOf(prev.getEndTime()))
    vars.put('commandAccepted', String.valueOf(prev.isSuccessful()))
}
final String caseId = vars.get('caseId')
if (vars.get('commandAccepted') != 'true') {
    SampleResult.setSuccessful(false)
    SampleResult.setResponseCode('412')
    SampleResult.setResponseMessage("${checkName}: not polled for case ${caseId}, the command before it was not accepted")
    return
}

final long commandAcceptedAt = Long.parseLong(vars.get('commandAcceptedAt'))
final long pollerTimeout = Long.parseLong(vars.get('pollerTimeout').trim())
final long pollInterval = Long.parseLong(vars.get('pollInterval').trim())
final List<String> values = check.variables.collect { vars.get(it) }

final def countMatchingRows = {
    // Borrow a connection per check, not per poll: holding one through the sleeps starves JMeter's shared pool
    final def connection = DataSourceElement.getConnection('sjpviewstore')
    try {
        final def statement = connection.prepareStatement(check.sql)
        try {
            values.eachWithIndex { value, index -> statement.setString(index + 1, value) }
            final def resultSet = statement.executeQuery()
            resultSet.next()
            return resultSet.getLong(1)
        } finally {
            statement.close()
        }
    } finally {
        connection.close()
    }
}

final long pollStarted = System.currentTimeMillis()
boolean found = countMatchingRows() >= check.expectedCount
while (!found && System.currentTimeMillis() - pollStarted < pollerTimeout) {
    Thread.sleep(pollInterval)
    found = countMatchingRows() >= check.expectedCount
}

final long lagMs = System.currentTimeMillis() - commandAcceptedAt
if (found) {
    props.get('sjpViewStoreLagsMs').add(lagMs)
    SampleResult.setResponseCode('200')
    SampleResult.setResponseMessage("${checkName}: case ${caseId} in the viewstore ${lagMs}ms after the command was accepted")
} else {
    props.get('sjpViewStoreChecksTimedOut').incrementAndGet()
    SampleResult.setSuccessful(false)
    SampleResult.setResponseCode('504')
    SampleResult.setResponseMessage("${checkName}: case ${caseId} not in the viewstore within ${pollerTimeout}ms")
    log.error("${checkName}: case ${caseId} not in the viewstore within ${pollerTimeout}ms")
}
