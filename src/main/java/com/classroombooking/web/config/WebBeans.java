package com.classroombooking.web.config;

import com.classroombooking.application.booking.BookingScheduleService;
import com.classroombooking.application.booking.BookingService;
import com.classroombooking.application.classroom.ClassroomService;
import com.classroombooking.application.customer.CustomerService;
import com.classroombooking.application.roomsearch.RoomRequirementsFactory;
import com.classroombooking.application.roomsearch.RoomSearchService;
import com.classroombooking.infrastructure.database.ConnectionFactory;
import com.classroombooking.infrastructure.database.DatabaseInitializer;
import com.classroombooking.infrastructure.persistence.JdbcBookingAvailabilityRepository;
import com.classroombooking.infrastructure.persistence.JdbcBookingRepository;
import com.classroombooking.infrastructure.persistence.JdbcBookingUserRepository;
import com.classroombooking.infrastructure.persistence.JdbcClassroomRepository;
import com.classroombooking.infrastructure.persistence.JdbcCustomerRepository;
import com.classroombooking.infrastructure.persistence.JdbcEquipmentRepository;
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
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;

/** Wires the existing console-era services and JDBC repositories as Spring beans. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(WebDatabaseProperties.class)
public class WebBeans {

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
    @DependsOn("databaseInitializer")
    JdbcCustomerRepository customerRepository(ConnectionFactory connectionFactory) {
        return new JdbcCustomerRepository(connectionFactory);
    }

    @Bean
    @DependsOn("databaseInitializer")
    JdbcClassroomRepository classroomRepository(ConnectionFactory connectionFactory) {
        return new JdbcClassroomRepository(connectionFactory);
    }

    @Bean
    @DependsOn("databaseInitializer")
    JdbcEquipmentRepository equipmentRepository(ConnectionFactory connectionFactory) {
        return new JdbcEquipmentRepository(connectionFactory);
    }

    @Bean
    @DependsOn("databaseInitializer")
    JdbcBookingRepository bookingRepository(ConnectionFactory connectionFactory) {
        return new JdbcBookingRepository(connectionFactory);
    }

    @Bean
    @DependsOn("databaseInitializer")
    JdbcBookingUserRepository bookingUserRepository(ConnectionFactory connectionFactory) {
        return new JdbcBookingUserRepository(connectionFactory);
    }

    @Bean
    @DependsOn("databaseInitializer")
    JdbcBookingAvailabilityRepository bookingAvailabilityRepository(ConnectionFactory connectionFactory) {
        return new JdbcBookingAvailabilityRepository(connectionFactory);
    }

    @Bean
    CustomerService customerService(JdbcCustomerRepository customerRepository) {
        return new CustomerService(customerRepository);
    }

    @Bean
    ClassroomService classroomService(JdbcClassroomRepository classroomRepository,
                                     JdbcEquipmentRepository equipmentRepository) {
        return new ClassroomService(classroomRepository, equipmentRepository);
    }

    @Bean
    RoomRequirementsFactory roomRequirementsFactory(JdbcEquipmentRepository equipmentRepository) {
        return new RoomRequirementsFactory(equipmentRepository);
    }

    @Bean
    RoomSearchService roomSearchService(JdbcClassroomRepository classroomRepository,
                                        JdbcBookingAvailabilityRepository availabilityRepository) {
        return new RoomSearchService(classroomRepository, availabilityRepository);
    }

    @Bean
    Clock bookingClock() {
        return Clock.system(ZoneId.of("Europe/Stockholm"));
    }

    @Bean
    BookingService bookingService(JdbcBookingRepository bookingRepository,
                                 JdbcBookingUserRepository bookingUserRepository,
                                 JdbcClassroomRepository classroomRepository,
                                 JdbcCustomerRepository customerRepository, Clock bookingClock) {
        return new BookingService(bookingRepository, bookingUserRepository,
                classroomRepository, customerRepository, bookingClock);
    }

    @Bean
    BookingScheduleService bookingScheduleService(JdbcBookingRepository bookingRepository,
                                                  Clock bookingClock) {
        return new BookingScheduleService(bookingRepository, bookingClock);
    }
}
