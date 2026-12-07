package com.sms.student.profile;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class StudentRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    private static Set<String> invalidFields(Object request) {
        return validator.validate(request).stream().map(ConstraintViolation::getPropertyPath)
                .map(Object::toString).collect(Collectors.toSet());
    }

    private static CreateStudentRequest create(String email, String first, String last, LocalDate dob) {
        return new CreateStudentRequest(email, first, last, dob);
    }

    @Test
    void aCompleteRequestIsValid() {
        assertThat(invalidFields(create("asha@sms.test", "Asha", "Rao", LocalDate.of(2012, 4, 9)))).isEmpty();
    }

    @Test
    void everyRequiredFieldIsChecked() {
        assertThat(invalidFields(create(null, null, null, null)))
                .containsExactlyInAnyOrder("email", "firstName", "lastName", "dateOfBirth");
        assertThat(invalidFields(create("", " ", "", LocalDate.of(2012, 4, 9))))
                .containsExactlyInAnyOrder("email", "firstName", "lastName");
    }

    @Test
    void theEmailMustLookLikeAnEmail() {
        assertThat(invalidFields(create("not-an-email", "A", "B", LocalDate.of(2012, 4, 9)))).containsExactly("email");
    }

    @Test
    void theDateOfBirthMustBeInThePast() {
        assertThat(invalidFields(create("a@sms.test", "A", "B", LocalDate.now().plusDays(1))))
                .containsExactly("dateOfBirth");
        assertThat(invalidFields(create("a@sms.test", "A", "B", LocalDate.now()))).containsExactly("dateOfBirth");
    }

    @Test
    void textFieldsHaveALengthLimit() {
        String tooLong = "x".repeat(101);
        assertThat(invalidFields(create("a@sms.test", tooLong, tooLong, LocalDate.of(2012, 4, 9))))
                .containsExactlyInAnyOrder("firstName", "lastName");
        assertThat(invalidFields(create("a".repeat(195) + "@sms.test", "A", "B", LocalDate.of(2012, 4, 9))))
                .contains("email");
    }

    @Test
    void anEmptySearchIsValidAndUsesDefaults() {
        SearchStudentRequest search = new SearchStudentRequest(null, null, null, null);

        assertThat(invalidFields(search)).isEmpty();
        assertThat(search.pageNoOrDefault()).isZero();
        assertThat(search.pageSizeOrDefault()).isEqualTo(10);
    }

    @Test
    void thePageSizeIsLimitedToOneHundred() {
        assertThat(invalidFields(new SearchStudentRequest(0, 100, null, null))).isEmpty();
        assertThat(invalidFields(new SearchStudentRequest(0, 101, null, null))).containsExactly("pageSize");
        assertThat(invalidFields(new SearchStudentRequest(0, 0, null, null))).containsExactly("pageSize");
        assertThat(invalidFields(new SearchStudentRequest(-1, 10, null, null))).containsExactly("pageNo");
    }
}
