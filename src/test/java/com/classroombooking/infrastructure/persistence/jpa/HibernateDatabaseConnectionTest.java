package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.infrastructure.database.DatabaseConfig;
import java.sql.Statement;
import java.util.HashMap;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Opt-in Hibernate connection probe; validates mappings and queries without initializing the schema. */
@EnabledIfSystemProperty(named = "db.hibernate.connection", matches = "true")
class HibernateDatabaseConnectionTest {
    @Test
    void validatesMappingsAndExecutesReadOnlyHibernateQuery() {
        DatabaseConfig database = DatabaseConfig.fromEnvironment();
        var settings = new HashMap<String, Object>();
        settings.put("hibernate.connection.url", database.jdbcUrl());
        settings.put("hibernate.connection.username", database.username());
        settings.put("hibernate.connection.password", database.password());
        settings.put("hibernate.connection.driver_class", "org.postgresql.Driver");
        settings.put("hibernate.hbm2ddl.auto", "validate");
        settings.put("hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy");

        StandardServiceRegistry registry = new StandardServiceRegistryBuilder().applySettings(settings).build();
        try {
            MetadataSources metadata = new MetadataSources(registry)
                    .addAnnotatedClass(BookingEntity.class)
                    .addAnnotatedClass(BookingUserEntity.class)
                    .addAnnotatedClass(ClassroomEntity.class)
                    .addAnnotatedClass(CustomerEntity.class)
                    .addAnnotatedClass(EquipmentEntity.class);
            try (SessionFactory sessionFactory = metadata.buildMetadata().buildSessionFactory();
                 var session = sessionFactory.openSession()) {
                var transaction = session.beginTransaction();
                try {
                    session.doWork(connection -> {
                        try (Statement statement = connection.createStatement()) {
                            statement.execute("SET TRANSACTION READ ONLY");
                        }
                    });
                    Long customerCount = session.createQuery(
                                    "select count(customer) from CustomerEntity customer", Long.class)
                            .getSingleResult();
                    assertTrue(customerCount >= 0);
                } finally {
                    transaction.rollback();
                }
            }
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }
}
