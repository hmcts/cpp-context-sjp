package uk.gov.moj.cpp.sjp.domain.verdict;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static uk.gov.moj.cpp.sjp.domain.verdict.VerdictType.NO_VERDICT;
import static uk.gov.moj.cpp.sjp.domain.verdict.VerdictTypeReferenceDataCode.VERDICT_TYPE_CODES;
import static uk.gov.moj.cpp.sjp.domain.verdict.VerdictTypeReferenceDataCode.referenceDataCodeFor;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class VerdictTypeReferenceDataCodeTest {

    @ParameterizedTest
    @CsvSource({
            "FOUND_GUILTY, G",
            "FOUND_NOT_GUILTY, N",
            "PROVED_SJP, PSJ"
    })
    void should_returnReferenceDataCode_when_verdictTypeIsAConviction(final VerdictType verdictType, final String expectedCode) {
        assertThat(referenceDataCodeFor(verdictType), is(Optional.of(expectedCode)));
    }

    @Test
    void should_returnEmpty_when_verdictTypeIsNoVerdict() {
        assertThat(referenceDataCodeFor(NO_VERDICT), is(Optional.empty()));
    }

    @Test
    void should_returnEmpty_when_verdictTypeIsNull() {
        assertThat(referenceDataCodeFor(null), is(Optional.empty()));
    }

    @Test
    void should_holdExactlyTheFourVerdictTypeCodes_when_mapIsInspected() {
        // must stay identical to the map the results VerdictConverter has always used
        assertThat(VERDICT_TYPE_CODES.size(), is(4));
        assertThat(VERDICT_TYPE_CODES.get("NO_VERDICT"), is("None"));
        assertThat(VERDICT_TYPE_CODES.get("FOUND_GUILTY"), is("G"));
        assertThat(VERDICT_TYPE_CODES.get("FOUND_NOT_GUILTY"), is("N"));
        assertThat(VERDICT_TYPE_CODES.get("PROVED_SJP"), is("PSJ"));
    }

    @Test
    void should_coverEveryVerdictType_when_mapIsInspected() {
        for (final VerdictType verdictType : VerdictType.values()) {
            assertThat(verdictType.name(), VERDICT_TYPE_CODES.containsKey(verdictType.name()), is(true));
        }
    }
}
