package com.classroombooking.web;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Web entry point for the classroom booking system; console entry point remains Main. */
@SpringBootApplication
public class ClassroomBookingWebApplication {

    public static void main(String[] args) {
        SpringApplication.run(ClassroomBookingWebApplication.class, args);
    }
}
