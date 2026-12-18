package uk.gov.moj.cpp.sjp.query.view.service;

import static java.lang.Boolean.TRUE;
import static java.time.LocalDate.now;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static java.util.Optional.of;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.moj.cpp.sjp.domain.decision.DecisionType.ADJOURN;
import static uk.gov.moj.cpp.sjp.domain.decision.DecisionType.DISMISS;
import static uk.gov.moj.cpp.sjp.domain.decision.DecisionType.FINANCIAL_PENALTY;
import static uk.gov.moj.cpp.sjp.domain.decision.DecisionType.REFER_FOR_COURT_HEARING;
import static uk.gov.moj.cpp.sjp.domain.decision.DecisionType.SET_ASIDE;
import static uk.gov.moj.cpp.sjp.domain.decision.DecisionType.WITHDRAW;
import static uk.gov.moj.cpp.sjp.query.view.service.ProsecutionCaseService.INACTIVE;
import static uk.gov.justice.core.courts.NotifiedPleaValue.NO_NOTIFICATION;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.moj.cpp.sjp.domain.plea.PleaType.AOCP_PENDING;
import static uk.gov.moj.cpp.sjp.domain.plea.PleaType.GUILTY;
import static uk.gov.moj.cpp.sjp.domain.plea.PleaType.GUILTY_REQUEST_HEARING;
import static uk.gov.moj.cpp.sjp.domain.plea.PleaType.NOT_GUILTY;
import static uk.gov.moj.cpp.sjp.domain.verdict.VerdictType.FOUND_GUILTY;
import static uk.gov.moj.cpp.sjp.domain.verdict.VerdictType.FOUND_NOT_GUILTY;
import static uk.gov.moj.cpp.sjp.domain.verdict.VerdictType.NO_VERDICT;
import static uk.gov.moj.cpp.sjp.domain.verdict.VerdictType.PROVED_SJP;
import static uk.gov.moj.cpp.sjp.query.view.util.JsonHelper.readJsonFromFile;
import static uk.gov.moj.cpp.sjp.query.view.util.builders.CaseDetailEntityBuilder.withDefaults;
import static java.util.Arrays.asList;

import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.moj.cpp.sjp.domain.Employer;
import uk.gov.moj.cpp.sjp.domain.decision.DecisionType;
import uk.gov.moj.cpp.sjp.domain.verdict.VerdictType;
import uk.gov.moj.cpp.sjp.persistence.entity.Address;
import uk.gov.moj.cpp.sjp.persistence.entity.CaseDecision;
import uk.gov.moj.cpp.sjp.persistence.entity.CaseDetail;
import uk.gov.moj.cpp.sjp.persistence.entity.DefendantDetail;
import uk.gov.moj.cpp.sjp.persistence.entity.LegalEntityDetails;
import uk.gov.moj.cpp.sjp.persistence.entity.OffenceDecision;
import uk.gov.moj.cpp.sjp.persistence.entity.OffenceDetail;
import uk.gov.moj.cpp.sjp.persistence.entity.PersonalDetails;
import uk.gov.moj.cpp.sjp.persistence.repository.CaseRepository;
import uk.gov.moj.cpp.sjp.persistence.repository.OnlinePleaDetailRepository;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.json.JsonObject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;


@ExtendWith(MockitoExtension.class)
class ProsecutionCaseServiceTest {

    private static final String OFFENCE_CODE = "CA03010";
    private static final ZonedDateTime NOW = ZonedDateTime.now();

    private static final String MAGISTRATES = "MAGISTRATES";
    private static final ZonedDateTime PLEA_DATE = ZonedDateTime.of(2026, 3, 14, 10, 30, 0, 0, ZoneOffset.UTC);
    private static final LocalDate CONVICTION_DATE = LocalDate.of(2026, 4, 2);
    private static final ZonedDateTime DECISION_SAVED_AT = ZonedDateTime.of(2026, 5, 11, 14, 0, 0, 0, ZoneOffset.UTC);
    private static final JsonObject REF_DATA_VERDICT_G = refDataVerdict("G", "Guilty", "GUILTY", "G");
    private static final JsonObject REF_DATA_VERDICT_N = refDataVerdict("N", "Not Guilty", "NOT_GUILTY", "N");
    private static final JsonObject REF_DATA_VERDICT_PSJ = refDataVerdict("PSJ", "Guilty", "GUILTY", "G");

    @InjectMocks
    private ProsecutionCaseService prosecutionCaseService;

    @Mock
    private CaseRepository caseRepository;

    @Mock
    private OnlinePleaDetailRepository onlinePleaDetailRepository;

    @Mock
    private ProsecutionCaseFileService prosecutionCaseFileService;

    @Mock
    private ReferenceDataService referenceDataService;

    @Mock
    private ReferenceDataOffencesService referenceDataOffencesService;

    @Mock
    private EmployerService employerService;


    @Test
    void shouldFindProsecutionCaseWhenDefendantIsPerson() {

        final CaseDetail caseDetail = withDefaults()
                .withDefendantDetail(createPersonDefendantDetail())
                .build();
        final JsonObject caseFileDetails = readJsonFromFile("data/prosecutioncasefile.query.case.json");
        final JsonObject nationality = readJsonFromFile("data/referencedata.query.nationality.json");
        final JsonObject prosecutor = readJsonFromFile("data/referencedata.query.prosecutor.json");

        when(caseRepository.findBy(caseDetail.getId())).thenReturn(caseDetail);
        when(prosecutionCaseFileService.getCaseFileDetails(caseDetail.getId())).thenReturn(of(caseFileDetails));
        when(referenceDataService.getProsecutor(any())).thenReturn(prosecutor);
        when(referenceDataService.getNationality(any())).thenReturn(of(nationality));
        when(employerService.getEmployer(caseDetail.getDefendant().getId())).thenReturn(of(mock(Employer.class)));

        final ProsecutionCase prosecutionCase = prosecutionCaseService.findProsecutionCase(caseDetail.getId());

        assertThat(prosecutionCase.getDefendants().get(0).getPersonDefendant().getPersonDetails().getFirstName(),is("John"));
        assertThat(prosecutionCase.getDefendants().get(0).getPersonDefendant().getPersonDetails().getLastName(),is("Smith"));
        assertThat(prosecutionCase.getDefendants().get(0).getPersonDefendant().getPersonDetails().getTitle(),is("MR"));
        assertThat(prosecutionCase.getDefendants().get(0).getPersonDefendant().getPersonDetails().getAddress().getPostcode(),is("WC1E 1EE"));

    }

    @Test
    void shouldFindProsecutionCaseWhenDefendantIsCompany() {

        final CaseDetail caseDetail = withDefaults()
                .withDefendantDetail(createLegalEntityDefendantDetails())
                .build();
        final JsonObject caseFileDetails = readJsonFromFile("data/prosecutioncasefile.query.case.json");
        final JsonObject nationality = readJsonFromFile("data/referencedata.query.nationality.json");
        final JsonObject prosecutor = readJsonFromFile("data/referencedata.query.prosecutor.json");

        when(caseRepository.findBy(caseDetail.getId())).thenReturn(caseDetail);
        when(prosecutionCaseFileService.getCaseFileDetails(caseDetail.getId())).thenReturn(of(caseFileDetails));
        when(referenceDataService.getProsecutor(any())).thenReturn(prosecutor);
        when(referenceDataService.getNationality(any())).thenReturn(of(nationality));
        when(employerService.getEmployer(caseDetail.getDefendant().getId())).thenReturn(of(mock(Employer.class)));

        final ProsecutionCase prosecutionCase = prosecutionCaseService.findProsecutionCase(caseDetail.getId());

        assertThat(prosecutionCase.getDefendants().get(0).getLegalEntityDefendant().getOrganisation().getName(),is("Legal Entity Name"));
        assertThat(prosecutionCase.getDefendants().get(0).getLegalEntityDefendant().getOrganisation().getAddress().getPostcode(),is("BH8 8RW"));

    }

    @Test
    void shouldPopulateDvlaOffenceCode() {
        final DefendantDetail defendantDetail = createPersonDefendantDetail();
        defendantDetail.setOffences(asList(OffenceDetail.builder()
                .setId(UUID.randomUUID())
                .setSequenceNumber(1)
                .setCode("CA03010")
                .build()));

        final CaseDetail caseDetail = withDefaults()
                .withDefendantDetail(defendantDetail)
                .build();

        final JsonObject caseFileDetails = readJsonFromFile("data/prosecutioncasefile.query.case.json");
        final JsonObject nationality = readJsonFromFile("data/referencedata.query.nationality.json");
        final JsonObject prosecutor = readJsonFromFile("data/referencedata.query.prosecutor.json");
        final JsonObject offenceData = readJsonFromFile("data/referencedataoffences.query.offences-list.json");
        final Map<String, JsonObject> offenceDefinitionByOffenceCode = new HashMap<>();
        offenceDefinitionByOffenceCode.put("CA03010", offenceData.getJsonArray("offences").getJsonObject(0));

        when(caseRepository.findBy(caseDetail.getId())).thenReturn(caseDetail);
        when(prosecutionCaseFileService.getCaseFileDetails(caseDetail.getId())).thenReturn(of(caseFileDetails));
        when(referenceDataService.getProsecutor(any())).thenReturn(prosecutor);
        when(referenceDataService.getNationality(any())).thenReturn(of(nationality));
        when(employerService.getEmployer(caseDetail.getDefendant().getId())).thenReturn(of(mock(Employer.class)));
        when(referenceDataOffencesService.getOffenceDefinitionsByOffenceCode(new HashSet<String>(asList("CA03010")), now())).thenReturn(offenceDefinitionByOffenceCode);
        when(referenceDataService.getOffenceData("CA03010")).thenReturn(of(offenceData.getJsonArray("offences").getJsonObject(0)));

        final ProsecutionCase prosecutionCase = prosecutionCaseService.findProsecutionCase(caseDetail.getId());

        assertNotNull(prosecutionCase.getDefendants().get(0).getOffences());
        assertThat(prosecutionCase.getDefendants().get(0).getOffences().size(), is(1));
        assertThat(prosecutionCase.getDefendants().get(0).getOffences().get(0).getDvlaOffenceCode(), is("DC10"));
    }

    @Test
    void shouldNotPopulateDvlaOffenceCodeIfNotAvailable() {
        final DefendantDetail defendantDetail = createPersonDefendantDetail();
        defendantDetail.setOffences(asList(OffenceDetail.builder()
                .setId(UUID.randomUUID())
                .setSequenceNumber(1)
                .setCode("CA03011")
                .build()));

        final CaseDetail caseDetail = withDefaults()
                .withDefendantDetail(defendantDetail)
                .build();

        final JsonObject caseFileDetails = readJsonFromFile("data/prosecutioncasefile.query.case.json");
        final JsonObject nationality = readJsonFromFile("data/referencedata.query.nationality.json");
        final JsonObject prosecutor = readJsonFromFile("data/referencedata.query.prosecutor.json");
        final JsonObject offenceData = readJsonFromFile("data/referencedataoffences.query.offences-list.json");
        final Map<String, JsonObject> offenceDefinitionByOffenceCode = new HashMap<>();
        offenceDefinitionByOffenceCode.put("CA03011", offenceData.getJsonArray("offences").getJsonObject(1));

        when(caseRepository.findBy(caseDetail.getId())).thenReturn(caseDetail);
        when(prosecutionCaseFileService.getCaseFileDetails(caseDetail.getId())).thenReturn(of(caseFileDetails));
        when(referenceDataService.getProsecutor(any())).thenReturn(prosecutor);
        when(referenceDataService.getNationality(any())).thenReturn(of(nationality));
        when(employerService.getEmployer(caseDetail.getDefendant().getId())).thenReturn(of(mock(Employer.class)));
        when(referenceDataOffencesService.getOffenceDefinitionsByOffenceCode(new HashSet<String>(asList("CA03011")), now())).thenReturn(offenceDefinitionByOffenceCode);
        when(referenceDataService.getOffenceData("CA03011")).thenReturn(of(offenceData.getJsonArray("offences").getJsonObject(1)));

        final ProsecutionCase prosecutionCase = prosecutionCaseService.findProsecutionCase(caseDetail.getId());

        assertNotNull(prosecutionCase.getDefendants().get(0).getOffences());
        assertThat(prosecutionCase.getDefendants().get(0).getOffences().size(), is(1));
        assertNull(prosecutionCase.getDefendants().get(0).getOffences().get(0).getDvlaOffenceCode());
    }

    @ParameterizedTest
    @EnumSource(value = DecisionType.class, names = {"WITHDRAW", "DISMISS", "DISCHARGE", "FINANCIAL_PENALTY", "NO_SEPARATE_PENALTY", "OATS"})
    void shouldMarkOffenceAsProceedingsConcludedWhenLatestDecisionIsConcluded(final DecisionType decisionType) {
        final OffenceDetail offence = createCompletedOffenceDetail(1);

        final List<Offence> offences = findOffences(singletonList(offence),
                singletonList(caseDecision(NOW, offenceDecision(offence, decisionType))));

        assertThat(offences.get(0).getProceedingsConcluded(), is(TRUE));
    }

    @ParameterizedTest
    @EnumSource(value = DecisionType.class, names = {"ADJOURN", "SET_ASIDE", "REFER_FOR_COURT_HEARING", "REFERRED_TO_OPEN_COURT", "REFERRED_FOR_FUTURE_SJP_SESSION"})
    void shouldNotSetProceedingsConcludedWhenLatestDecisionIsNotConcluded(final DecisionType decisionType) {
        final OffenceDetail offence = createOffenceDetail(1);
        // referral decisions are final in SJP and set the completed flag, but the offence is still live elsewhere
        offence.setCompleted(decisionType.isFinal());

        final List<Offence> offences = findOffences(singletonList(offence),
                singletonList(caseDecision(NOW, offenceDecision(offence, decisionType))));

        assertNull(offences.get(0).getProceedingsConcluded());
    }

    @Test
    void shouldMarkOnlyConcludedOffencesAsProceedingsConcludedWhenCaseIsPartlyDecided() {
        final OffenceDetail concludedOffence = createCompletedOffenceDetail(1);
        final OffenceDetail referredOffence = createCompletedOffenceDetail(2);

        final List<Offence> offences = findOffences(asList(concludedOffence, referredOffence),
                singletonList(caseDecision(NOW,
                        offenceDecision(concludedOffence, FINANCIAL_PENALTY),
                        offenceDecision(referredOffence, REFER_FOR_COURT_HEARING))));

        assertThat(offences.get(0).getProceedingsConcluded(), is(TRUE));
        assertNull(offences.get(1).getProceedingsConcluded());
    }

    @Test
    void shouldNotSetProceedingsConcludedWhenOffenceHasNoDecision() {
        final List<Offence> offences = findOffences(asList(createOffenceDetail(1), createOffenceDetail(2)), emptyList());

        assertNull(offences.get(0).getProceedingsConcluded());
        assertNull(offences.get(1).getProceedingsConcluded());
    }

    @Test
    void shouldMarkOffenceAsProceedingsConcludedWhenAdjournedOffenceIsLaterFined() {
        final OffenceDetail offence = createCompletedOffenceDetail(1);

        // supplied out of order to prove the latest decision is chosen by savedAt, not list position
        final List<Offence> offences = findOffences(singletonList(offence), asList(
                caseDecision(NOW, offenceDecision(offence, FINANCIAL_PENALTY)),
                caseDecision(NOW.minusDays(28), offenceDecision(offence, ADJOURN))));

        assertThat(offences.get(0).getProceedingsConcluded(), is(TRUE));
    }

    @Test
    void shouldNotSetProceedingsConcludedWhenFinedOffenceIsLaterSetAside() {
        final OffenceDetail offence = createOffenceDetail(1);

        final List<Offence> offences = findOffences(singletonList(offence), asList(
                caseDecision(NOW, offenceDecision(offence, SET_ASIDE)),
                caseDecision(NOW.minusDays(28), offenceDecision(offence, FINANCIAL_PENALTY))));

        assertNull(offences.get(0).getProceedingsConcluded());
    }

    @Test
    void shouldNotSetProceedingsConcludedWhenApplicationDecisionIsSetAside() {
        final OffenceDetail offence = createCompletedOffenceDetail(1);
        // a granted stat dec / reopening: CaseApplicationListener.handleApplicationDecisionSetAside clears
        // the completed flag but records no new offence decision, so the latest decision is still concluded
        offence.setCompleted(false);

        final List<Offence> offences = findOffences(singletonList(offence),
                singletonList(caseDecision(NOW, offenceDecision(offence, FINANCIAL_PENALTY))));

        assertNull(offences.get(0).getProceedingsConcluded());
    }

    private OffenceDetail createCompletedOffenceDetail(final int sequenceNumber) {
        final OffenceDetail offenceDetail = createOffenceDetail(sequenceNumber);
        offenceDetail.setCompleted(true);
        return offenceDetail;
    }

    @Test
    void should_mapPleaAndVerdictWithoutOriginatingHearingId_when_offenceHasNoDecision() {
        // no decision: the offence is not concluded, so the STAT DEC rules do not apply
        final OffenceDetail offence = createOffenceDetail(1);
        offence.setPlea(GUILTY);
        offence.setPleaDate(PLEA_DATE);
        offence.setConviction(PROVED_SJP);
        offence.setConvictionDate(CONVICTION_DATE);
        when(referenceDataService.getVerdictTypesByJurisdiction(MAGISTRATES)).thenReturn(allRefDataVerdicts());

        final List<Offence> offences = findOffences(singletonList(offence));

        final Plea plea = offences.get(0).getPlea();
        assertNotNull(plea);
        assertThat(plea.getOffenceId(), is(offence.getId()));
        assertThat(plea.getPleaDate(), is("2026-03-14"));
        assertThat(plea.getPleaValue(), is("GUILTY"));
        assertNull(plea.getOriginatingHearingId());

        final Verdict verdict = offences.get(0).getVerdict();
        assertNotNull(verdict);
        assertThat(verdict.getOffenceId(), is(offence.getId()));
        assertThat(verdict.getVerdictDate(), is("2026-04-02"));
        assertNull(verdict.getOriginatingHearingId());
        assertThat(verdict.getVerdictType().getId(), is(UUID.fromString(REF_DATA_VERDICT_PSJ.getString("id"))));
        assertThat(verdict.getVerdictType().getCategory(), is("Guilty"));
        assertThat(verdict.getVerdictType().getCategoryType(), is("GUILTY"));
        assertThat(verdict.getVerdictType().getVerdictCode(), is("PSJ"));
        assertThat(verdict.getVerdictType().getCjsVerdictCode(), is("G"));

        // conviction date is unchanged by the new mapping
        assertThat(offences.get(0).getConvictionDate(), is("2026-04-02"));
        verify(referenceDataService, times(1)).getVerdictTypesByJurisdiction(MAGISTRATES);
    }

    @Test
    void should_setOriginatingHearingIdToCaseDecisionId_when_offenceHasDecision() {
        // the results context publishes the SJP decision as a hearing whose id is the case decision id
        final OffenceDetail offence = createCompletedOffenceDetail(1);
        offence.setPlea(GUILTY);
        offence.setPleaDate(PLEA_DATE);
        offence.setConviction(PROVED_SJP);
        offence.setConvictionDate(CONVICTION_DATE);
        when(referenceDataService.getVerdictTypesByJurisdiction(MAGISTRATES)).thenReturn(allRefDataVerdicts());
        final CaseDecision decision = caseDecision(NOW, offenceDecision(offence, FINANCIAL_PENALTY, PROVED_SJP, CONVICTION_DATE));

        final List<Offence> offences = findOffences(singletonList(offence), singletonList(decision));

        assertThat(offences.get(0).getPlea().getOriginatingHearingId(), is(decision.getId()));
        assertThat(offences.get(0).getVerdict().getOriginatingHearingId(), is(decision.getId()));
    }

    @Test
    void should_setOriginatingHearingIdToLatestCaseDecisionId_when_offenceIsDecidedMoreThanOnce() {
        final OffenceDetail offence = createCompletedOffenceDetail(1);
        offence.setPlea(GUILTY);
        offence.setPleaDate(PLEA_DATE);
        offence.setConviction(PROVED_SJP);
        offence.setConvictionDate(CONVICTION_DATE);
        when(referenceDataService.getVerdictTypesByJurisdiction(MAGISTRATES)).thenReturn(allRefDataVerdicts());
        final CaseDecision adjourned = caseDecision(NOW.minusDays(28), offenceDecision(offence, ADJOURN, NO_VERDICT, null));
        final CaseDecision convicted = caseDecision(NOW, offenceDecision(offence, FINANCIAL_PENALTY, PROVED_SJP, CONVICTION_DATE));

        // supplied out of order to prove the latest decision is chosen by savedAt, not list position
        final List<Offence> offences = findOffences(singletonList(offence), asList(convicted, adjourned));

        assertThat(offences.get(0).getPlea().getOriginatingHearingId(), is(convicted.getId()));
        assertThat(offences.get(0).getVerdict().getOriginatingHearingId(), is(convicted.getId()));
    }

    @Test
    void should_setOriginatingHearingIdPerOffence_when_offencesAreDecidedInDifferentDecisions() {
        final OffenceDetail decided = createCompletedOffenceDetail(1);
        decided.setPlea(GUILTY);
        decided.setPleaDate(PLEA_DATE);
        final OffenceDetail undecided = createOffenceDetail(2);
        undecided.setPlea(NOT_GUILTY);
        undecided.setPleaDate(PLEA_DATE);
        final CaseDecision decision = caseDecision(NOW, offenceDecision(decided, FINANCIAL_PENALTY));

        final List<Offence> offences = findOffences(asList(decided, undecided), singletonList(decision));

        assertThat(offences.get(0).getPlea().getOriginatingHearingId(), is(decision.getId()));
        assertNull(offences.get(1).getPlea().getOriginatingHearingId());
    }

    @Test
    void should_omitPlea_when_offenceHasNoPlea() {
        final OffenceDetail offence = createOffenceDetail(1);

        final List<Offence> offences = findOffences(singletonList(offence));

        assertNull(offences.get(0).getPlea());
        assertNull(offences.get(0).getVerdict());
        assertThat(offences.get(0).getNotifiedPlea().getNotifiedPleaValue(), is(NO_NOTIFICATION));
        verify(referenceDataService, never()).getVerdictTypesByJurisdiction(any());
    }

    @Test
    void should_omitVerdictAndSkipReferenceDataLookup_when_convictionIsNoVerdict() {
        final OffenceDetail offence = createOffenceDetail(1);
        offence.setCompleted(true);
        offence.setConviction(NO_VERDICT);

        final List<Offence> offences = findOffences(singletonList(offence));

        assertNull(offences.get(0).getVerdict());
        verify(referenceDataService, never()).getVerdictTypesByJurisdiction(any());
    }

    @Test
    void should_mapNotGuiltyVerdict_when_offenceIsDismissed() {
        // a dismissal is not a conviction, so offence.conviction stays null; the verdict comes from the decision
        final OffenceDetail offence = createCompletedOffenceDetail(1);
        when(referenceDataService.getVerdictTypesByJurisdiction(MAGISTRATES)).thenReturn(allRefDataVerdicts());

        final List<Offence> offences = findOffences(singletonList(offence),
                singletonList(caseDecision(NOW, offenceDecision(offence, DISMISS, FOUND_NOT_GUILTY, CONVICTION_DATE))));

        final Verdict verdict = offences.get(0).getVerdict();
        assertNotNull(verdict);
        assertThat(verdict.getOffenceId(), is(offence.getId()));
        assertThat(verdict.getVerdictDate(), is("2026-04-02"));
        assertThat(verdict.getVerdictType().getVerdictCode(), is("N"));
        assertThat(verdict.getVerdictType().getCategoryType(), is("NOT_GUILTY"));
        assertNull(offences.get(0).getConvictionDate());
        verify(referenceDataService, times(1)).getVerdictTypesByJurisdiction(MAGISTRATES);
    }

    @Test
    void should_dateNotGuiltyVerdictOnDecisionSavedDate_when_dismissDecisionHasNoConvictionDate() {
        // DismissOffenceDecision is stored without a conviction date
        final OffenceDetail offence = createCompletedOffenceDetail(1);
        when(referenceDataService.getVerdictTypesByJurisdiction(MAGISTRATES)).thenReturn(allRefDataVerdicts());

        final List<Offence> offences = findOffences(singletonList(offence), asList(
                caseDecision(DECISION_SAVED_AT, offenceDecision(offence, DISMISS, FOUND_NOT_GUILTY, null)),
                caseDecision(DECISION_SAVED_AT.minusDays(28), offenceDecision(offence, ADJOURN, NO_VERDICT, null))));

        final Verdict verdict = offences.get(0).getVerdict();
        assertNotNull(verdict);
        assertThat(verdict.getVerdictType().getVerdictCode(), is("N"));
        assertThat(verdict.getVerdictDate(), is("2026-05-11"));
        assertNull(offences.get(0).getConvictionDate());
    }

    @ParameterizedTest
    @EnumSource(value = DecisionType.class, names = {"DISMISS", "ADJOURN", "REFER_FOR_COURT_HEARING"})
    void should_mapNotGuiltyVerdict_when_latestDecisionVerdictIsFoundNotGuilty(final DecisionType decisionType) {
        // the verdict comes from the decision, whatever decision type carries FOUND_NOT_GUILTY
        final OffenceDetail offence = createCompletedOffenceDetail(1);
        when(referenceDataService.getVerdictTypesByJurisdiction(MAGISTRATES)).thenReturn(allRefDataVerdicts());

        final List<Offence> offences = findOffences(singletonList(offence),
                singletonList(caseDecision(DECISION_SAVED_AT, offenceDecision(offence, decisionType, FOUND_NOT_GUILTY, null))));

        final Verdict verdict = offences.get(0).getVerdict();
        assertNotNull(verdict);
        assertThat(verdict.getVerdictType().getVerdictCode(), is("N"));
        assertThat(verdict.getVerdictType().getCategoryType(), is("NOT_GUILTY"));
        assertThat(verdict.getVerdictDate(), is("2026-05-11"));
    }

    @Test
    void should_notMapVerdict_when_dismissedOffenceIsNoLongerCompleted() {
        // a granted stat dec / reopening clears completed without recording a new offence decision
        final OffenceDetail offence = createOffenceDetail(1);
        offence.setCompleted(false);

        final List<Offence> offences = findOffences(singletonList(offence),
                singletonList(caseDecision(NOW, offenceDecision(offence, DISMISS, FOUND_NOT_GUILTY, CONVICTION_DATE))));

        assertNull(offences.get(0).getVerdict());
        verify(referenceDataService, never()).getVerdictTypesByJurisdiction(any());
    }

    @Test
    void should_notMapVerdict_when_offenceIsWithdrawn() {
        final OffenceDetail offence = createCompletedOffenceDetail(1);

        final List<Offence> offences = findOffences(singletonList(offence),
                singletonList(caseDecision(NOW, offenceDecision(offence, WITHDRAW, NO_VERDICT, null))));

        assertNull(offences.get(0).getVerdict());
        verify(referenceDataService, never()).getVerdictTypesByJurisdiction(any());
    }

    @Test
    void should_returnNullPlea_when_pleaIsAocpPending() {
        // called directly: getNotifiedPlea intentionally still throws for AOCP_PENDING via findProsecutionCase
        final OffenceDetail offence = createOffenceDetail(1);
        offence.setPlea(AOCP_PENDING);
        offence.setPleaDate(PLEA_DATE);

        assertNull(ProsecutionCaseService.createPleaView(offence, null));
    }

    @Test
    void should_returnNullPlea_when_offenceHasNoPlea_directCall() {
        assertNull(ProsecutionCaseService.createPleaView(createOffenceDetail(1), null));
    }

    @Test
    void should_sendGuiltyRequestHearingAsIs_when_pleaIsGuiltyRequestHearing() {
        final OffenceDetail offence = createOffenceDetail(1);
        offence.setPlea(GUILTY_REQUEST_HEARING);
        offence.setPleaDate(PLEA_DATE);

        final Plea plea = ProsecutionCaseService.createPleaView(offence, null);

        assertNotNull(plea);
        assertThat(plea.getOffenceId(), is(offence.getId()));
        assertThat(plea.getPleaDate(), is("2026-03-14"));
        assertThat(plea.getPleaValue(), is("GUILTY_REQUEST_HEARING"));
        assertNull(plea.getOriginatingHearingId());
    }

    @Test
    void should_useLocalDateOfPleaDate_when_pleaDateHasTimeAndOffset() {
        final OffenceDetail offence = createOffenceDetail(1);
        offence.setPlea(GUILTY);
        offence.setPleaDate(ZonedDateTime.of(2026, 3, 14, 23, 45, 0, 0, ZoneOffset.ofHours(1)));

        final Plea plea = ProsecutionCaseService.createPleaView(offence, null);

        assertThat(plea.getPleaDate(), is("2026-03-14"));
        assertNull(plea.getOriginatingHearingId());
    }

    @ParameterizedTest
    @CsvSource({"FOUND_GUILTY, G", "FOUND_NOT_GUILTY, N", "PROVED_SJP, PSJ"})
    void should_resolveVerdictTypeFromReferenceData_when_convictionRecorded(final VerdictType conviction, final String expectedVerdictCode) {
        final OffenceDetail offence = createOffenceDetail(1);
        offence.setConviction(conviction);
        offence.setConvictionDate(CONVICTION_DATE);
        when(referenceDataService.getVerdictTypesByJurisdiction(MAGISTRATES)).thenReturn(allRefDataVerdicts());

        final List<Offence> offences = findOffences(singletonList(offence));

        final Verdict verdict = offences.get(0).getVerdict();
        assertNotNull(verdict);
        assertThat(verdict.getVerdictType().getVerdictCode(), is(expectedVerdictCode));
        final JsonObject expectedRefData = allRefDataVerdicts().stream()
                .filter(v -> v.getString("verdictCode").equals(expectedVerdictCode))
                .findFirst().orElseThrow(IllegalStateException::new);
        assertThat(verdict.getVerdictType().getId(), is(UUID.fromString(expectedRefData.getString("id"))));
        assertThat(verdict.getVerdictType().getCjsVerdictCode(), is(expectedRefData.getString("cjsVerdictCode")));
        assertThat(verdict.getVerdictType().getDescription(), is(expectedRefData.getString("description")));
    }

    @Test
    void should_omitVerdict_when_referenceDataHasNoEntryForVerdictCode() {
        final OffenceDetail offence = createOffenceDetail(1);
        offence.setConviction(FOUND_GUILTY);
        offence.setConvictionDate(CONVICTION_DATE);
        when(referenceDataService.getVerdictTypesByJurisdiction(MAGISTRATES)).thenReturn(singletonList(REF_DATA_VERDICT_N));

        final List<Offence> offences = findOffences(singletonList(offence));

        assertNull(offences.get(0).getVerdict());
        // convictionDate is still populated even though no verdict could be resolved
        assertThat(offences.get(0).getConvictionDate(), is("2026-04-02"));
    }

    @Test
    void should_lookUpVerdictTypesOnlyOnce_when_multipleOffencesHaveVerdicts() {
        final OffenceDetail offence1 = createOffenceDetail(1);
        offence1.setConviction(FOUND_GUILTY);
        offence1.setConvictionDate(CONVICTION_DATE);
        final OffenceDetail offence2 = createOffenceDetail(2);
        offence2.setConviction(PROVED_SJP);
        offence2.setConvictionDate(CONVICTION_DATE);
        when(referenceDataService.getVerdictTypesByJurisdiction(MAGISTRATES)).thenReturn(allRefDataVerdicts());

        final List<Offence> offences = findOffences(asList(offence1, offence2));

        assertThat(offences.get(0).getVerdict().getVerdictType().getVerdictCode(), is("G"));
        assertThat(offences.get(0).getVerdict().getOffenceId(), is(offence1.getId()));
        assertThat(offences.get(1).getVerdict().getVerdictType().getVerdictCode(), is("PSJ"));
        assertThat(offences.get(1).getVerdict().getOffenceId(), is(offence2.getId()));
        verify(referenceDataService, times(1)).getVerdictTypesByJurisdiction(MAGISTRATES);
    }

    @ParameterizedTest
    @CsvSource({"true", "false"})
    void should_useMagistratesVerdictType_when_referenceDataAlsoReturnsCrownEntryWithSameVerdictCode(final boolean crownFirst) {
        final OffenceDetail offence = createOffenceDetail(1);
        offence.setConviction(FOUND_GUILTY);
        offence.setConvictionDate(CONVICTION_DATE);
        final JsonObject crownGuilty = refDataVerdict("G", "Guilty", "GUILTY_BY_JURY_CONVICTED", "G", "CROWN");
        when(referenceDataService.getVerdictTypesByJurisdiction(MAGISTRATES)).thenReturn(crownFirst
                ? asList(crownGuilty, REF_DATA_VERDICT_G)
                : asList(REF_DATA_VERDICT_G, crownGuilty));

        final List<Offence> offences = findOffences(singletonList(offence));

        final Verdict verdict = offences.get(0).getVerdict();
        assertNotNull(verdict);
        assertThat(verdict.getVerdictType().getId(), is(UUID.fromString(REF_DATA_VERDICT_G.getString("id"))));
        assertThat(verdict.getVerdictType().getCategoryType(), is("GUILTY"));
    }

    @Test
    void should_omitVerdict_when_onlyCrownEntryMatchesVerdictCode() {
        final OffenceDetail offence = createOffenceDetail(1);
        offence.setConviction(FOUND_GUILTY);
        offence.setConvictionDate(CONVICTION_DATE);
        when(referenceDataService.getVerdictTypesByJurisdiction(MAGISTRATES))
                .thenReturn(singletonList(refDataVerdict("G", "Guilty", "GUILTY_BY_JURY_CONVICTED", "G", "CROWN")));

        final List<Offence> offences = findOffences(singletonList(offence));

        assertNull(offences.get(0).getVerdict());
    }

    @Test
    void should_acceptVerdictType_when_referenceDataEntryHasNoJurisdiction() {
        final OffenceDetail offence = createOffenceDetail(1);
        offence.setConviction(PROVED_SJP);
        offence.setConvictionDate(CONVICTION_DATE);
        final JsonObject noJurisdiction = createObjectBuilder()
                .add("id", UUID.randomUUID().toString())
                .add("category", "Guilty")
                .add("categoryType", "GUILTY")
                .add("verdictCode", "PSJ")
                .add("cjsVerdictCode", "G")
                .build();
        when(referenceDataService.getVerdictTypesByJurisdiction(MAGISTRATES)).thenReturn(singletonList(noJurisdiction));

        final List<Offence> offences = findOffences(singletonList(offence));

        assertThat(offences.get(0).getVerdict().getVerdictType().getId(), is(UUID.fromString(noJurisdiction.getString("id"))));
        assertThat(offences.get(0).getVerdict().getVerdictType().getDescription(), is(nullValue()));
    }

    private OffenceDetail createOffenceDetail(final int sequenceNumber) {
        // offences are held in a TreeSet ordered by sequence number, so each needs a distinct one
        return OffenceDetail.builder()
                .setId(UUID.randomUUID())
                .setSequenceNumber(sequenceNumber)
                .setCode(OFFENCE_CODE)
                .build();
    }

    private static JsonObject refDataVerdict(final String verdictCode, final String category, final String categoryType, final String cjsVerdictCode) {
        return refDataVerdict(verdictCode, category, categoryType, cjsVerdictCode, MAGISTRATES);
    }

    private static JsonObject refDataVerdict(final String verdictCode, final String category, final String categoryType,
                                             final String cjsVerdictCode, final String jurisdiction) {
        return createObjectBuilder()
                .add("id", UUID.randomUUID().toString())
                .add("category", category)
                .add("description", "Description of " + verdictCode)
                .add("categoryType", categoryType)
                .add("jurisdiction", jurisdiction)
                .add("verdictCode", verdictCode)
                .add("cjsVerdictCode", cjsVerdictCode)
                .build();
    }

    private static List<JsonObject> allRefDataVerdicts() {
        return asList(REF_DATA_VERDICT_G, REF_DATA_VERDICT_N, REF_DATA_VERDICT_PSJ);
    }

    private List<Offence> findOffences(final List<OffenceDetail> offenceDetails) {
        return findOffences(offenceDetails, emptyList());
    }

    private static CaseDecision caseDecision(final ZonedDateTime savedAt, final OffenceDecision... offenceDecisions) {
        final CaseDecision caseDecision = new CaseDecision();
        caseDecision.setId(UUID.randomUUID());
        caseDecision.setSavedAt(savedAt);
        caseDecision.setOffenceDecisions(asList(offenceDecisions));
        return caseDecision;
    }

    private static OffenceDecision offenceDecision(final OffenceDetail offence, final DecisionType decisionType) {
        return offenceDecision(offence, decisionType, null, null);
    }

    private static OffenceDecision offenceDecision(final OffenceDetail offence, final DecisionType decisionType,
                                                   final VerdictType verdictType, final LocalDate convictionDate) {
        return new OffenceDecision(offence.getId(), UUID.randomUUID(), decisionType, verdictType, convictionDate, null) {
        };
    }

    private List<Offence> findOffences(final List<OffenceDetail> offenceDetails, final List<CaseDecision> caseDecisions) {
        final DefendantDetail defendantDetail = createPersonDefendantDetail();
        defendantDetail.setOffences(offenceDetails);

        final CaseDetail caseDetail = withDefaults()
                .withDefendantDetail(defendantDetail)
                .build();
        caseDetail.setCaseDecisions(caseDecisions);

        final JsonObject caseFileDetails = readJsonFromFile("data/prosecutioncasefile.query.case.json");
        final JsonObject nationality = readJsonFromFile("data/referencedata.query.nationality.json");
        final JsonObject prosecutor = readJsonFromFile("data/referencedata.query.prosecutor.json");
        final JsonObject offenceData = readJsonFromFile("data/referencedataoffences.query.offences-list.json");
        final Map<String, JsonObject> offenceDefinitionByOffenceCode = new HashMap<>();
        offenceDefinitionByOffenceCode.put(OFFENCE_CODE, offenceData.getJsonArray("offences").getJsonObject(0));

        when(caseRepository.findBy(caseDetail.getId())).thenReturn(caseDetail);
        when(prosecutionCaseFileService.getCaseFileDetails(caseDetail.getId())).thenReturn(of(caseFileDetails));
        when(referenceDataService.getProsecutor(any())).thenReturn(prosecutor);
        when(referenceDataService.getNationality(any())).thenReturn(of(nationality));
        when(employerService.getEmployer(caseDetail.getDefendant().getId())).thenReturn(of(mock(Employer.class)));
        when(referenceDataOffencesService.getOffenceDefinitionsByOffenceCode(new HashSet<String>(asList(OFFENCE_CODE)), now())).thenReturn(offenceDefinitionByOffenceCode);
        when(referenceDataService.getOffenceData(OFFENCE_CODE)).thenReturn(of(offenceData.getJsonArray("offences").getJsonObject(0)));

        final ProsecutionCase prosecutionCase = prosecutionCaseService.findProsecutionCase(caseDetail.getId());

        final List<Offence> offences = prosecutionCase.getDefendants().get(0).getOffences();
        assertThat(offences.size(), is(offenceDetails.size()));
        for (int i = 0; i < offenceDetails.size(); i++) {
            assertThat(offences.get(i).getId(), is(offenceDetails.get(i).getId()));
        }
        assertThat(prosecutionCase.getCaseStatus(), is(INACTIVE));
        return offences;
    }

    private DefendantDetail createPersonDefendantDetail() {
        final DefendantDetail defendantDetail = new DefendantDetail(UUID.randomUUID());

        final PersonalDetails personalDetails = new PersonalDetails();
        personalDetails.setTitle("Mr");
        personalDetails.setFirstName("John");
        personalDetails.setLastName("Smith");
        personalDetails.setDateOfBirth(LocalDate.parse("1980-10-12"));
        defendantDetail.setAddress(new Address("2 Kings Avenue", "", "", "", "", "WC1E 1EE"));
        defendantDetail.setPersonalDetails(personalDetails);

        return defendantDetail;
    }

    private DefendantDetail createLegalEntityDefendantDetails() {
        final DefendantDetail defendantDetail = new DefendantDetail(UUID.randomUUID());

        final LegalEntityDetails legalEntityDetails = new LegalEntityDetails();
        legalEntityDetails.setLegalEntityName("Legal Entity Name");
        defendantDetail.setAddress(new Address("2 Kings Avenue", "", "", "", "", "BH8 8RW"));
        defendantDetail.setLegalEntityDetails(legalEntityDetails);
        return defendantDetail;
    }

}
