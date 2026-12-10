package uk.gov.moj.cpp.sjp.domain.verdict;

import static java.util.Collections.unmodifiableMap;
import static java.util.Optional.empty;
import static java.util.Optional.ofNullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Maps an SJP {@link VerdictType} to the {@code verdictCode} used by reference data verdict types.
 */
public final class VerdictTypeReferenceDataCode {

    /**
     * Keyed by {@link VerdictType#name()}. Insertion-ordered and null-tolerant on lookup, matching the
     * map the results VerdictConverter has always used.
     */
    public static final Map<String, String> VERDICT_TYPE_CODES = createVerdictTypeCodes();

    private VerdictTypeReferenceDataCode() {
    }

    private static Map<String, String> createVerdictTypeCodes() {
        final Map<String, String> codes = new LinkedHashMap<>();
        codes.put(VerdictType.NO_VERDICT.name(), "None");
        codes.put(VerdictType.FOUND_GUILTY.name(), "G");
        codes.put(VerdictType.FOUND_NOT_GUILTY.name(), "N");
        codes.put(VerdictType.PROVED_SJP.name(), "PSJ");
        return unmodifiableMap(codes);
    }

    /**
     * @return the reference data verdict code, or empty when there is no verdict (null or {@code NO_VERDICT})
     */
    public static Optional<String> referenceDataCodeFor(final VerdictType verdictType) {
        if (verdictType == null || verdictType == VerdictType.NO_VERDICT) {
            return empty();
        }
        return ofNullable(VERDICT_TYPE_CODES.get(verdictType.name()));
    }
}
