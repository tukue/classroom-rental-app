package com.classroombooking.web.config;

import com.classroombooking.application.booking.BookingSeriesService;
import com.classroombooking.application.booking.BookingScheduleService;
import com.classroombooking.application.booking.BookingService;
import com.classroombooking.application.booking.BookingLifecycleService;
import com.classroombooking.application.classroom.ClassroomService;
import com.classroombooking.application.customer.CustomerService;
import com.classroombooking.application.equipment.EquipmentCatalogService;
import com.classroombooking.application.roomsearch.RoomRequirementsFactory;
import com.classroombooking.application.roomsearch.RoomSearchService;
import com.classroombooking.domain.repository.BookingAvailabilityRepository;
import com.classroombooking.domain.repository.BookingSeriesRepository;
import com.classroombooking.domain.repository.BookingRepository;
import com.classroombooking.domain.repository.BookingLifecycleRepository;
import com.classroombooking.domain.repository.BookingScheduleRepository;
import com.classroombooking.domain.repository.BookingUserRepository;
import com.classroombooking.domain.repository.ClassroomRepository;
import com.classroombooking.domain.repository.CustomerRepository;
import com.classroombooking.domain.repository.EquipmentRepository;
import com.classroombooking.domain.repository.EquipmentCatalogRepository;
import com.classroombooking.infrastructure.database.ConnectionFactory;
import com.classroombooking.infrastructure.database.DatabaseInitializer;
import com.classroombooking.infrastructure.persistence.jpa.JpaBookingAvailabilityRepository;
import com.classroombooking.infrastructure.persistence.jpa.JpaBookingSeriesRepository;
import com.classroombooking.infrastructure.persistence.jpa.JpaBookingRepository;
import com.classroombooking.infrastructure.persistence.jpa.JpaBookingLifecycleRepository;
import com.classroombooking.infrastructure.persistence.jpa.JpaBookingScheduleRepository;
import com.classroombooking.infrastructure.persistence.jpa.JpaBookingUserRepository;
import com.classroombooking.infrastructure.persistence.jpa.JpaClassroomRepository;
import com.classroombooking.infrastructure.persistence.jpa.JpaCustomerRepository;
import com.classroombooking.infrastructure.persistence.jpa.JpaEquipmentRepository;
import com.classroombooking.infrastructure.persistence.jpa.JpaEquipmentCatalogRepository;
import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.ZoneId;
import javax.sql.DataSource;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.boot.autoconfigure.domain.EntityScan;

/** Wires web services to their domain ports; web persistence is provided by Hibernate adapters. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(WebDatabaseProperties.class)
@EntityScan("com.classroombooking.infrastructure.persistence.jpa")
@Import({JpaBookingAvailabilityRepository.class, JpaBookingRepository.class,
        JpaBookingScheduleRepository.class, JpaBookingUserRepository.class,
        JpaBookingLifecycleRepository.class,
        JpaBookingSeriesRepository.class,
        JpaClassroomRepository.class, JpaCustomerRepository.class,
        JpaEquipmentRepository.class, JpaEquipmentCatalogRepository.class})
public class WebBeans {

    /** Schema migrations must complete before Hibernate validates the database schema. */
    @Bean
    static BeanFactoryPostProcessor entityManagerFactoryAfterMigrations(Environment environment) {
        return beanFactory -> {
            if (!beanFactory.containsBeanDefinition("entityManagerFactory")) {
                if (environment.getProperty("app.jpa.require-entity-manager-factory", Boolean.class, true)) {
                    throw new IllegalStateException("Bean 'entityManagerFactory' not found; cannot guarantee "
                            + "database migrations run before Hibernate schema validation.");
                }
                return;
            }
            BeanDefinition definition = beanFactory.getBeanDefinition("entityManagerFactory");
            String[] existing = definition.getDependsOn();
            String[] dependencies = existing == null ? new String[1] : java.util.Arrays.copyOf(existing,
                    existing.length + 1);
            dependencies[dependencies.length - 1] = "databaseInitializer";
            definition.setDependsOn(dependencies);
        };
    }

    @Bean
    @ConfigurationProperties("spring.datasource.hikari")
    HikariDataSource dataSource(WebDatabaseProperties properties) {
        var config = WebDatabaseConfig.fromProperties(
                properties.jdbcUrl(), properties.username(), properties.password());
        return DataSourceBuilder.create().type(HikariDataSource.class)
                .url(config.jdbcUrl()).username(config.username()).password(config.password()).build();
    }

    @Bean
    ConnectionFactory connectionFactory(DataSource dataSource) {
        return dataSource::getConnection;
    }

    /** Applies pending schema migrations and optional seed before the web server accepts requests. */
    @Bean
    DatabaseInitializer databaseInitializer(ConnectionFactory connectionFactory,
                                            WebDatabaseProperties databaseProperties) {
        DatabaseInitializer initializer = new DatabaseInitializer(connectionFactory);
        try {
            initializer.initialize(databaseProperties.seedDemo());
        } catch (SQLException | IOException exception) {
            throw new IllegalStateException(
                    "Database initialization failed. Check its configuration and logs.", exception);
        }
        return initializer;
    }

    @Bean
    BookingSeriesService bookingSeriesService(
            BookingService bookings, BookingSeriesRepository series,
            BookingLifecycleRepository lifecycle, Clock bookingClock) {
        return new BookingSeriesService(bookings, series, lifecycle, bookingClock);
    }

    @Bean
    CustomerService customerService(CustomerRepository customerRepository) {
        return new CustomerService(customerRepository);
    }

    @Bean
    ClassroomService classroomService(ClassroomRepository classroomRepository,
                                     EquipmentRepository equipmentRepository) {
        return new ClassroomService(classroomRepository, equipmentRepository);
    }

    @Bean
    EquipmentCatalogService equipmentCatalogService(EquipmentCatalogRepository catalog) {
        return new EquipmentCatalogService(catalog);
    }

    @Bean
    RoomRequirementsFactory roomRequirementsFactory(EquipmentRepository equipmentRepository) {
        return new RoomRequirementsFactory(equipmentRepository);
    }

    @Bean
    RoomSearchService roomSearchService(ClassroomRepository classroomRepository,
                                        BookingAvailabilityRepository availabilityRepository) {
        return new RoomSearchService(classroomRepository, availabilityRepository);
    }

    @Bean
    BookingLifecycleService bookingLifecycleService(
            BookingLifecycleRepository repository, Clock bookingClock) {
        return new BookingLifecycleService(repository, bookingClock);
    }

    @Bean
    Clock bookingClock() {
        return Clock.system(ZoneId.of("Europe/Stockholm"));
    }

    @Bean
    BookingService bookingService(BookingRepository bookingRepository,
                                 BookingUserRepository bookingUserRepository,
                                 ClassroomRepository classroomRepository,
                                 CustomerRepository customerRepository, Clock bookingClock) {
        return new BookingService(bookingRepository, bookingUserRepository,
                classroomRepository, customerRepository, bookingClock);
    }

    @Bean
    BookingScheduleService bookingScheduleService(BookingScheduleRepository bookingRepository,
                                                  Clock bookingClock) {
        return new BookingScheduleService(bookingRepository, bookingClock);
    }
}
