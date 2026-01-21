package com.study.payment.infrastructure;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class InfrastructureTest {

    @Autowired
    private DataSource dataSource;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private TestEntityRepository testEntityRepository;

    @Test
    @DisplayName("데이터베이스 연결은 정상이며 유효한 연결을 반환해야 함")
    void databaseConnectionHealthCheck() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            assertThat(connection).isNotNull();
            assertThat(connection.isValid(5)).isTrue();
        }
    }

    @Test
    @DisplayName("JPA EntityManager는 연결되고 작동해야 함")
    void entityManagerConnectionTest() {
        assertThat(entityManager).isNotNull();
        assertThat(entityManager.isOpen()).isTrue();
    }

    @Test
    @DisplayName("Repository는 엔티티를 성공적으로 저장하고 찾아야 함")
    void repositorySaveAndFindTest() {
        TestEntity entity = TestEntity.create("test-name");

        TestEntity savedEntity = testEntityRepository.save(entity);
        entityManager.flush();

        assertThat(savedEntity.getId()).isNotNull();
        assertThat(savedEntity.getName()).isEqualTo("test-name");

        Optional<TestEntity> foundEntity = testEntityRepository.findById(savedEntity.getId());

        assertThat(foundEntity).isPresent();
        assertThat(foundEntity.get().getName()).isEqualTo("test-name");
    }
}
