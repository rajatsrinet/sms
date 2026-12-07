package com.sms.staff.profile;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.sms.common.security.Permission;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class StaffRequestValidationTest {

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

    private static CreateStaffRequest create(String email, String first, String last, StaffRole role,
            String designation) {
        return new CreateStaffRequest(email, first, last, role, designation, null);
    }

    @Test
    void aCompleteRequestIsValidAndDesignationAndJoiningDateAreOptional() {
        assertThat(invalidFields(create("anita@sms.test", "Anita", "Sharma", StaffRole.TEACHER, "Maths"))).isEmpty();
        assertThat(invalidFields(create("anita@sms.test", "Anita", "Sharma", StaffRole.ADMIN, null))).isEmpty();
    }

    @Test
    void everyRequiredFieldIsChecked() {
        assertThat(invalidFields(create(null, null, null, null, null)))
                .containsExactlyInAnyOrder("email", "firstName", "lastName", "role");
        assertThat(invalidFields(create("", " ", "", StaffRole.TEACHER, null)))
                .containsExactlyInAnyOrder("email", "firstName", "lastName");
    }

    @Test
    void theEmailMustLookLikeAnEmail() {
        assertThat(invalidFields(create("not-an-email", "A", "B", StaffRole.TEACHER, null))).containsExactly("email");
    }

    @Test
    void textFieldsHaveALengthLimit() {
        String tooLong = "x".repeat(101);
        assertThat(invalidFields(create("a@sms.test", tooLong, tooLong, StaffRole.TEACHER, tooLong)))
                .containsExactlyInAnyOrder("firstName", "lastName", "designation");
    }

    @Test
    void anEmptySearchIsValidAndUsesDefaults() {
        SearchStaffRequest search = new SearchStaffRequest(null, null, null, null, null);

        assertThat(invalidFields(search)).isEmpty();
        assertThat(search.pageNoOrDefault()).isZero();
        assertThat(search.pageSizeOrDefault()).isEqualTo(10);
    }

    @Test
    void thePageSizeIsLimitedToOneHundred() {
        assertThat(invalidFields(new SearchStaffRequest(0, 100, null, null, null))).isEmpty();
        assertThat(invalidFields(new SearchStaffRequest(0, 101, null, null, null))).containsExactly("pageSize");
        assertThat(invalidFields(new SearchStaffRequest(0, 0, null, null, null))).containsExactly("pageSize");
        assertThat(invalidFields(new SearchStaffRequest(-1, 10, null, null, null))).containsExactly("pageNo");
    }

    @Test
    void eachStaffRoleNeedsItsOwnRegisterPermission() {
        assertThat(StaffRole.ADMIN.registerPermission()).isEqualTo(Permission.REGISTER_ADMIN);
        assertThat(StaffRole.PRINCIPAL.registerPermission()).isEqualTo(Permission.REGISTER_PRINCIPAL);
        assertThat(StaffRole.TEACHER.registerPermission()).isEqualTo(Permission.REGISTER_TEACHER);
    }
}
