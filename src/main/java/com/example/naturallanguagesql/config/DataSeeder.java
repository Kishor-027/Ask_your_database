package com.example.naturallanguagesql.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Order(1)
public class DataSeeder implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public DataSeeder(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        seedSampleDataIfEmpty();
    }

    public void seedSampleDataIfEmpty() {
        Integer studentCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM STUDENTS", Integer.class);
        if (studentCount == null || studentCount == 0) {
            jdbcTemplate.update(
                    "INSERT INTO STUDENTS (NAME, DEPARTMENT, YEAR_OF_STUDY) VALUES (?, ?, ?)",
                    "Arun", "AIML", 3);
            jdbcTemplate.update(
                    "INSERT INTO STUDENTS (NAME, DEPARTMENT, YEAR_OF_STUDY) VALUES (?, ?, ?)",
                    "Priya", "CSE", 3);
            jdbcTemplate.update(
                    "INSERT INTO STUDENTS (NAME, DEPARTMENT, YEAR_OF_STUDY) VALUES (?, ?, ?)",
                    "Kavin", "AIML", 2);
            jdbcTemplate.update(
                    "INSERT INTO STUDENTS (NAME, DEPARTMENT, YEAR_OF_STUDY) VALUES (?, ?, ?)",
                    "Divya", "IT", 4);
        }

        Integer courseCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM COURSES", Integer.class);
        if (courseCount == null || courseCount == 0) {
            jdbcTemplate.update(
                    "INSERT INTO COURSES (COURSE_NAME, CREDITS) VALUES (?, ?)",
                    "Java Programming", 4);
            jdbcTemplate.update(
                    "INSERT INTO COURSES (COURSE_NAME, CREDITS) VALUES (?, ?)",
                    "Database Systems", 3);
            jdbcTemplate.update(
                    "INSERT INTO COURSES (COURSE_NAME, CREDITS) VALUES (?, ?)",
                    "Machine Learning", 4);
        }

        Integer marksCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM MARKS", Integer.class);
        if (marksCount == null || marksCount == 0) {
            Long arun = findStudentId("Arun");
            Long priya = findStudentId("Priya");
            Long kavin = findStudentId("Kavin");
            Long divya = findStudentId("Divya");

            Long java = findCourseId("Java Programming");
            Long db = findCourseId("Database Systems");
            Long ml = findCourseId("Machine Learning");

            insertMark(arun, java, 85.00);
            insertMark(arun, db, 92.00);
            insertMark(priya, java, 76.00);
            insertMark(priya, db, 88.00);
            insertMark(kavin, ml, 95.00);
            insertMark(divya, java, 67.00);
        }
    }

    private Long findStudentId(String name) {
        return jdbcTemplate.queryForObject(
                "SELECT ID FROM STUDENTS WHERE NAME = ? FETCH FIRST 1 ROW ONLY",
                Long.class,
                name
        );
    }

    private Long findCourseId(String courseName) {
        return jdbcTemplate.queryForObject(
                "SELECT ID FROM COURSES WHERE COURSE_NAME = ? FETCH FIRST 1 ROW ONLY",
                Long.class,
                courseName
        );
    }

    private void insertMark(Long studentId, Long courseId, double score) {
        if (studentId != null && courseId != null) {
            jdbcTemplate.update(
                    "INSERT INTO MARKS (STUDENT_ID, COURSE_ID, MARKS) VALUES (?, ?, ?)",
                    studentId, courseId, score);
        }
    }
}
