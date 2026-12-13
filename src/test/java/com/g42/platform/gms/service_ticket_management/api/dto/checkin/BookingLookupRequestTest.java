package com.g42.platform.gms.service_ticket_management.api.dto.checkin;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Check-in tra lịch hẹn theo mã — phải nhận cả mã cũ MST_ lẫn mã mới theo xưởng (ST-SX-0001). */
class BookingLookupRequestTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    private static BookingLookupRequest request(String code) {
        BookingLookupRequest r = new BookingLookupRequest();
        r.setBookingCode(code);
        return r;
    }

    @ParameterizedTest
    @ValueSource(strings = {"ST-SX-0001", "ST-SX-12345", "HN2ABC-SX-0042", "ST-BH-0007", "MST_ABC234"})
    void acceptsOldAndBranchPrefixedCodes(String code) {
        assertTrue(validator.validate(request(code)).isEmpty(), code);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "ST SX 0001", "<script>", "ST-SX-0001;DROP"})
    void rejectsBlankOrOddCharacters(String code) {
        assertFalse(validator.validate(request(code)).isEmpty(), code);
    }
}
