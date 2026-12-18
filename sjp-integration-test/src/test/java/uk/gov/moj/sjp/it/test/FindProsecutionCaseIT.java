package uk.gov.moj.sjp.it.test;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.hasNoJsonPath;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.util.UUID.fromString;
import static java.util.UUID.randomUUID;
import static java.util.Arrays.asList;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.core.Is.is;
import static uk.gov.justice.json.schemas.domains.sjp.Language.W;
import static uk.gov.moj.cpp.sjp.domain.SessionType.MAGISTRATE;
import static uk.gov.moj.cpp.sjp.domain.decision.Discharge.createDischarge;
import static uk.gov.moj.cpp.sjp.domain.decision.OffenceDecisionInformation.createOffenceDecisionInformation;
import static uk.gov.moj.cpp.sjp.domain.decision.discharge.DischargeType.CONDITIONAL;
import static uk.gov.moj.cpp.sjp.domain.decision.discharge.PeriodUnit.MONTH;
import static uk.gov.moj.cpp.sjp.domain.decision.imposition.PaymentType.PAY_TO_COURT;
import static uk.gov.moj.cpp.sjp.domain.disability.DisabilityNeeds.NO_DISABILITY_NEEDS;
import static uk.gov.moj.cpp.sjp.domain.plea.PleaType.GUILTY;
import static uk.gov.moj.cpp.sjp.domain.verdict.VerdictType.FOUND_GUILTY;
import static uk.gov.moj.cpp.sjp.domain.verdict.VerdictType.NO_VERDICT;
import static uk.gov.moj.sjp.it.command.CreateCase.CreateCasePayloadBuilder.withDefaults;
import static uk.gov.moj.sjp.it.command.CreateCase.createCaseForPayloadBuilder;
import static uk.gov.moj.sjp.it.helper.AssignmentHelper.requestCaseAssignmentAndConfirm;
import static uk.gov.moj.sjp.it.helper.CaseHelper.pollUntilCaseReady;
import static uk.gov.moj.sjp.it.helper.DecisionHelper.saveDecision;
import static uk.gov.moj.sjp.it.helper.DecisionHelper.saveDefaultDecision;
import static uk.gov.moj.sjp.it.helper.SessionHelper.startSessionAndConfirm;
import static uk.gov.moj.sjp.it.helper.SetPleasHelper.setPleas;
import static uk.gov.moj.sjp.it.model.ProsecutingAuthority.DVLA;
import static uk.gov.moj.sjp.it.model.ProsecutingAuthority.TFL;
import static uk.gov.moj.sjp.it.model.ProsecutingAuthority.TVL;
import static uk.gov.moj.sjp.it.pollingquery.CasePoller.getCase;
import static uk.gov.moj.sjp.it.pollingquery.CasePoller.pollForCase;
import static uk.gov.moj.sjp.it.pollingquery.CasePoller.pollUntilCaseStatusCompleted;
import static uk.gov.moj.sjp.it.pollingquery.CasePoller.pollUntilProsecutionCaseByIdIsOk;
import static uk.gov.moj.sjp.it.stub.IdMapperStub.stubForIdMapperSuccess;
import static uk.gov.moj.sjp.it.stub.ProgressionServiceStub.stubReferCaseToCourtCommand;
import static uk.gov.moj.sjp.it.stub.ProsecutionCaseFileServiceStub.stubCaseDetails;
import static uk.gov.moj.sjp.it.stub.ReferenceDataServiceStub.stubCountryNationalities;
import static uk.gov.moj.sjp.it.stub.ReferenceDataServiceStub.stubDefaultCourtByCourtHouseOUCodeQuery;
import static uk.gov.moj.sjp.it.stub.ReferenceDataServiceStub.stubEnforcementAreaByPostcode;
import static uk.gov.moj.sjp.it.stub.ReferenceDataServiceStub.stubEthnicities;
import static uk.gov.moj.sjp.it.stub.ReferenceDataServiceStub.stubHearingTypesQuery;
import static uk.gov.moj.sjp.it.stub.ReferenceDataServiceStub.stubProsecutorQuery;
import static uk.gov.moj.sjp.it.stub.ReferenceDataServiceStub.stubQueryOffencesByCode;
import static uk.gov.moj.sjp.it.stub.ReferenceDataServiceStub.stubReferralDocumentMetadataQuery;
import static uk.gov.moj.sjp.it.stub.ReferenceDataServiceStub.stubReferralReason;
import static uk.gov.moj.sjp.it.stub.ReferenceDataServiceStub.stubReferralReasonsQuery;
import static uk.gov.moj.sjp.it.stub.ReferenceDataServiceStub.stubRegionByPostcode;
import static uk.gov.moj.sjp.it.util.CaseAssignmentRestrictionHelper.provisionCaseAssignmentRestrictions;
import static uk.gov.moj.sjp.it.util.Defaults.DEFAULT_LONDON_COURT_HOUSE_OU_CODE;
import static uk.gov.moj.sjp.it.util.SjpDatabaseCleaner.cleanViewStore;
import static uk.gov.moj.sjp.it.util.UrnProvider.generate;

import uk.gov.justice.json.schemas.domains.sjp.User;
import uk.gov.moj.cpp.sjp.domain.DefendantCourtInterpreter;
import uk.gov.moj.cpp.sjp.domain.DefendantCourtOptions;
import uk.gov.moj.cpp.sjp.domain.decision.CourtDetails;
import uk.gov.moj.cpp.sjp.domain.decision.Discharge;
import uk.gov.moj.cpp.sjp.domain.decision.ReferForCourtHearing;
import uk.gov.moj.cpp.sjp.domain.decision.discharge.DischargePeriod;
import uk.gov.moj.cpp.sjp.domain.decision.imposition.CostsAndSurcharge;
import uk.gov.moj.cpp.sjp.domain.decision.imposition.FinancialImposition;
import uk.gov.moj.cpp.sjp.domain.decision.imposition.InstallmentPeriod;
import uk.gov.moj.cpp.sjp.domain.decision.imposition.Installments;
import uk.gov.moj.cpp.sjp.domain.decision.imposition.Payment;
import uk.gov.moj.cpp.sjp.domain.decision.imposition.PaymentTerms;
import uk.gov.moj.sjp.it.command.CreateCase;
import uk.gov.moj.sjp.it.model.DecisionCommand;
import uk.gov.moj.sjp.it.model.PleaInfo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import javax.ws.rs.core.Response;

import com.google.common.collect.Sets;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@SuppressWarnings("squid:S2699")
public class FindProsecutionCaseIT extends BaseIntegrationTest {

    private final UUID caseId = randomUUID();
    private final UUID offenceId1 = randomUUID();
    private final UUID defendantId = randomUUID();
    private final String caseUrn = generate(TFL);

    private static final String LIBRA_OFFENCE_CODE1 = "PS00001";
    private static final String NATIONAL_INSURANCE_NUMBER = "BB333333B";
    private final UUID prosecutorId = randomUUID();
    private final String LEGAL_ENTITY_NAME = "Legal Entity Name";

    private static final UUID REFERRAL_REASON_ID = randomUUID();
    private static final UUID HEARING_TYPE_ID = fromString("06b0c2bf-3f98-46ed-ab7e-56efaf9ecced");
    private static final String HEARING_CODE = "PLE";
    private static final String NATIONAL_COURT_CODE = "1080";
    private static final String MAGISTRATES_FOUND_GUILTY_VERDICT_CODE = "G";

    @BeforeEach
    public void setUp() throws Exception {
        cleanViewStore();

        provisionCaseAssignmentRestrictions(Sets.newHashSet(TFL, TVL, DVLA));
        stubProsecutorQuery(TFL.name(), TFL.getFullName(), prosecutorId);
        stubQueryOffencesByCode(LIBRA_OFFENCE_CODE1);
        stubCountryNationalities("stub-data/referencedata.query.country-nationality.json");
        stubEthnicities("stub-data/referencedata.query.ethnicities.json");
        stubCaseDetails(caseId, "stub-data/prosecutioncasefile.query.case-details-welsh.json");
    }

    @Test
    public void shouldFindProsecutionCase() {
        createCaseWithSingleOffence();
        pollUntilProsecutionCaseByIdIsOk(caseId, allOf(
                withJsonPath("$.id", is(caseId.toString())),
                withJsonPath("$.prosecutionCaseIdentifier.prosecutionAuthorityId", is(prosecutorId.toString())),
                withJsonPath("$.prosecutionCaseIdentifier.prosecutionAuthorityCode", is("TFL")),
                withJsonPath("$.prosecutionCaseIdentifier.prosecutionAuthorityReference", is(caseUrn)),
                withJsonPath("$.defendants[0].id", is(defendantId.toString())),
                withJsonPath("$.defendants[0].masterDefendantId", is(defendantId.toString())),
                withJsonPath("$.defendants[0].prosecutionCaseId", is(caseId.toString())),
                withJsonPath("$.defendants[0].personDefendant.personDetails.firstName", is("David")),
                withJsonPath("$.defendants[0].personDefendant.personDetails.lastName", is("LLOYD")),
                withJsonPath("$.defendants[0].personDefendant.personDetails.nationalInsuranceNumber", is(NATIONAL_INSURANCE_NUMBER)),
                withJsonPath("$.defendants[0].offences[0].id", is(offenceId1.toString())),
                withJsonPath("$.defendants[0].offences[0].dvlaOffenceCode", is("DC10")),
                // no decision yet: the offence is live, so proceedingsConcluded is omitted (not false)
                hasNoJsonPath("$.defendants[0].offences[0].proceedingsConcluded"),
                // no plea entered and no conviction recorded, so neither is sent to CC
                hasNoJsonPath("$.defendants[0].offences[0].plea"),
                hasNoJsonPath("$.defendants[0].offences[0].verdict")
        ));
    }

    @Test
    public void shouldMarkOffenceAsProceedingsConcludedWhenFinalDecisionSaved() {
        final CreateCase.CreateCasePayloadBuilder createCasePayloadBuilder = createCaseWithSingleOffence();
        final String postcode = createCasePayloadBuilder.getDefendantBuilder().getAddressBuilder().getPostcode();
        stubEnforcementAreaByPostcode(postcode, "1080", "Bedfordshire Magistrates' Court");
        stubRegionByPostcode("1080", "DEFENDANT_REGION");

        pollUntilCaseReady(caseId);
        // saves a DISMISS decision, which is final, so the offence is marked completed in the viewstore
        saveDefaultDecision(caseId, offenceId1);

        pollUntilProsecutionCaseByIdIsOk(caseId, allOf(
                withJsonPath("$.id", is(caseId.toString())),
                withJsonPath("$.caseStatus", is("INACTIVE")),
                withJsonPath("$.defendants[0].offences[0].id", is(offenceId1.toString())),
                withJsonPath("$.defendants[0].offences[0].proceedingsConcluded", is(true))
        ));
    }

    @Test
    public void shouldNotMarkOffenceAsProceedingsConcludedWhenReferredForCourtHearing() {
        stubDefaultCourtByCourtHouseOUCodeQuery();
        stubReferralReasonsQuery(REFERRAL_REASON_ID, HEARING_CODE, "referral reason");
        stubReferralReason(REFERRAL_REASON_ID.toString(), "stub-data/referencedata.referral-reason.json");
        stubHearingTypesQuery(HEARING_TYPE_ID.toString(), HEARING_CODE, "Plea & Trial Preparation");
        stubReferralDocumentMetadataQuery(randomUUID().toString(), "SJPN");
        stubReferCaseToCourtCommand();
        stubForIdMapperSuccess(Response.Status.OK);

        createCaseWithSingleOffence();
        pollUntilCaseReady(caseId);

        final UUID sessionId = randomUUID();
        startSessionAndConfirm(sessionId, USER_ID, DEFAULT_LONDON_COURT_HOUSE_OU_CODE, MAGISTRATE);
        requestCaseAssignmentAndConfirm(sessionId, USER_ID, caseId);

        final ReferForCourtHearing referForCourtHearing = new ReferForCourtHearing(null,
                List.of(createOffenceDecisionInformation(offenceId1, NO_VERDICT)), REFERRAL_REASON_ID, "listing notes", 10,
                new DefendantCourtOptions(new DefendantCourtInterpreter("French", true), true, NO_DISABILITY_NEEDS), null);
        saveDecision(new DecisionCommand(sessionId, caseId, null, new User("John", "Smith", USER_ID), List.of(referForCourtHearing), null));
        pollForCase(caseId, new Matcher[]{withJsonPath("$.caseDecisions[0].offenceDecisions[0].decisionType", is("REFER_FOR_COURT_HEARING"))});

        // the referral is final in SJP, but the offence is still live in the criminal court, so it is not concluded
        pollUntilProsecutionCaseByIdIsOk(caseId, allOf(
                withJsonPath("$.id", is(caseId.toString())),
                withJsonPath("$.defendants[0].offences[0].id", is(offenceId1.toString())),
                hasNoJsonPath("$.defendants[0].offences[0].proceedingsConcluded"),
                // referred with NO_VERDICT: there is no verdict to send to CC
                hasNoJsonPath("$.defendants[0].offences[0].verdict")
        ));
    }

    @Test
    public void shouldReturnPleaAndVerdictWhenGuiltyPleaIsDecidedWithConviction() {
        // starting a session looks up the court house by OU code
        stubDefaultCourtByCourtHouseOUCodeQuery();
        final CreateCase.CreateCasePayloadBuilder createCasePayloadBuilder = createCaseWithSingleOffence();
        final String postcode = createCasePayloadBuilder.getDefendantBuilder().getAddressBuilder().getPostcode();
        stubEnforcementAreaByPostcode(postcode, NATIONAL_COURT_CODE, "Bedfordshire Magistrates' Court");
        stubRegionByPostcode(NATIONAL_COURT_CODE, "DEFENDANT_REGION");
        pollUntilCaseReady(caseId);

        setPleas(caseId, defendantId, new PleaInfo(offenceId1, GUILTY));

        final UUID sessionId = randomUUID();
        startSessionAndConfirm(sessionId, USER_ID, DEFAULT_LONDON_COURT_HOUSE_OU_CODE, MAGISTRATE);
        requestCaseAssignmentAndConfirm(sessionId, USER_ID, caseId);

        final Discharge discharge = createDischarge(null, createOffenceDecisionInformation(offenceId1, FOUND_GUILTY), CONDITIONAL,
                new DischargePeriod(2, MONTH), new BigDecimal(230), null, false, null, null);
        discharge.getOffenceDecisionInformation().setPressRestrictable(false);
        saveDecision(new DecisionCommand(sessionId, caseId, null, new User("John", "Smith", USER_ID), asList(discharge), financialImposition()));
        pollUntilCaseStatusCompleted(caseId);

        // the results context publishes the SJP decision as a hearing whose id is the case decision id,
        // so the plea and verdict originate from that hearing and the hearing treats them as cloned
        final String caseDecisionId = getCase(caseId, withJsonPath("$.caseDecisions[0].id", notNullValue()))
                .getJsonArray("caseDecisions").getJsonObject(0).getString("id");

        // plea date is recorded from the plea event timestamp, which may be in UTC rather than the test JVM zone
        final Matcher<String> today = anyOf(is(LocalDate.now().toString()), is(LocalDate.now(ZoneOffset.UTC).toString()));

        pollUntilProsecutionCaseByIdIsOk(caseId, allOf(
                withJsonPath("$.id", is(caseId.toString())),
                withJsonPath("$.defendants[0].offences[0].id", is(offenceId1.toString())),
                // unchanged fields
                withJsonPath("$.defendants[0].offences[0].notifiedPlea.notifiedPleaValue", is("NOTIFIED_GUILTY")),
                withJsonPath("$.defendants[0].offences[0].convictionDate", is(LocalDate.now().toString())),
                // plea
                withJsonPath("$.defendants[0].offences[0].plea.offenceId", is(offenceId1.toString())),
                withJsonPath("$.defendants[0].offences[0].plea.pleaDate", today),
                withJsonPath("$.defendants[0].offences[0].plea.pleaValue", is("GUILTY")),
                withJsonPath("$.defendants[0].offences[0].plea.originatingHearingId", is(caseDecisionId)),
                // verdict
                withJsonPath("$.defendants[0].offences[0].verdict.offenceId", is(offenceId1.toString())),
                withJsonPath("$.defendants[0].offences[0].verdict.verdictDate", is(LocalDate.now().toString())),
                withJsonPath("$.defendants[0].offences[0].verdict.verdictType.verdictCode", is(MAGISTRATES_FOUND_GUILTY_VERDICT_CODE)),
                withJsonPath("$.defendants[0].offences[0].verdict.verdictType.cjsVerdictCode", is("G")),
                withJsonPath("$.defendants[0].offences[0].verdict.verdictType.description", is("Found guilty")),
                // MAGISTRATES "G" (Guilty), not the CROWN "G" jury conviction that shares the same verdict code
                withJsonPath("$.defendants[0].offences[0].verdict.verdictType.categoryType", is("GUILTY")),
                withJsonPath("$.defendants[0].offences[0].verdict.originatingHearingId", is(caseDecisionId))
        ));
    }

    @Test
    public void shouldFindProsecutionCaseWhenDefendantIsCompany() {
        createCaseWithSingleOffenceForCompany();
        pollUntilProsecutionCaseByIdIsOk(caseId, allOf(
                withJsonPath("$.id", is(caseId.toString())),
                withJsonPath("$.prosecutionCaseIdentifier.prosecutionAuthorityId", is(prosecutorId.toString())),
                withJsonPath("$.prosecutionCaseIdentifier.prosecutionAuthorityCode", is("TFL")),
                withJsonPath("$.prosecutionCaseIdentifier.prosecutionAuthorityReference", is(caseUrn)),
                withJsonPath("$.defendants[0].id", is(defendantId.toString())),
                withJsonPath("$.defendants[0].masterDefendantId", is(defendantId.toString())),
                withJsonPath("$.defendants[0].prosecutionCaseId", is(caseId.toString())),
                withJsonPath("$.defendants[0].legalEntityDefendant.organisation.name", is(LEGAL_ENTITY_NAME)),
                withJsonPath("$.defendants[0].offences[0].id", is(offenceId1.toString())),
                withJsonPath("$.defendants[0].offences[0].dvlaOffenceCode", is("DC10"))
        ));
    }

    private FinancialImposition financialImposition() {
        return new FinancialImposition(
                new CostsAndSurcharge(new BigDecimal(120), null, new BigDecimal(32), null, null, true),
                new Payment(new BigDecimal(272), PAY_TO_COURT, "No information from defendant", null,
                        new PaymentTerms(false, null, new Installments(new BigDecimal(20), InstallmentPeriod.MONTHLY, LocalDate.now().plusDays(30))),
                        new CourtDetails(NATIONAL_COURT_CODE, "Bedfordshire Magistrates' Court")));
    }

    private CreateCase.CreateCasePayloadBuilder createCaseWithSingleOffence() {
        final CreateCase.CreateCasePayloadBuilder createCasePayloadBuilder = withDefaults()
                .withId(caseId)
                .withProsecutingAuthority(TFL)
                .withOffenceBuilder(CreateCase.OffenceBuilder.withDefaults()
                        .withId(offenceId1)
                        .withLibraOffenceCode(LIBRA_OFFENCE_CODE1))
                .withDefendantBuilder(CreateCase.DefendantBuilder.withDefaults()
                        .withId(defendantId)
                        .withNationalInsuranceNumber(NATIONAL_INSURANCE_NUMBER)
                        .withHearingLanguage(W))
                .withId(caseId)
                .withUrn(caseUrn);


        createCaseForPayloadBuilder(createCasePayloadBuilder);
        return createCasePayloadBuilder;
    }

    private void createCaseWithSingleOffenceForCompany() {
        final CreateCase.CreateCasePayloadBuilder createCasePayloadBuilder = withDefaults()
                .withId(caseId)
                .withProsecutingAuthority(TFL)
                .withOffenceBuilder(CreateCase.OffenceBuilder.withDefaults()
                        .withId(offenceId1)
                        .withLibraOffenceCode(LIBRA_OFFENCE_CODE1))
                .withDefendantBuilder(CreateCase.DefendantBuilder.withDefaults()
                        .withId(defendantId)
                        .withTitle(null)
                        .withFirstName(null)
                        .withGender(null)
                        .withDateOfBirth(null)
                        .withDriverNumber(null)
                        .withDriverLicenceDetails(null)
                        .withLegalEntityName(LEGAL_ENTITY_NAME)
                        .withNationalInsuranceNumber(null)
                        .withHearingLanguage(W))
                .withId(caseId)
                .withUrn(caseUrn);

        createCaseForPayloadBuilder(createCasePayloadBuilder);
    }

}
