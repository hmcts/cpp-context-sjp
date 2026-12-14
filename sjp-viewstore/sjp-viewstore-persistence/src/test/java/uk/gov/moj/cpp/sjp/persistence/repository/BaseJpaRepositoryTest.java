package uk.gov.moj.cpp.sjp.persistence.repository;
import org.junit.jupiter.api.extension.ExtensionContext;
import uk.gov.justice.services.test.utils.persistence.HibernateTestEntityManagerProvider;

import org.junit.jupiter.api.extension.RegisterExtension;

public abstract class BaseJpaRepositoryTest {

    private static final String PERSISTENCE_UNIT = "sjp-test-persistence-unit";

    @RegisterExtension
    static final HibernateTestEntityManagerProvider hibernateTestEntityManagerProvider = new HibernateTestEntityManagerProvider(PERSISTENCE_UNIT) {
        @Override
        public void afterAll(final ExtensionContext context) {
            // Shared by all repository test classes, so don't close the factory here.
            // afterEach still rolls back and closes the EntityManager per test.
        }
    };

}
