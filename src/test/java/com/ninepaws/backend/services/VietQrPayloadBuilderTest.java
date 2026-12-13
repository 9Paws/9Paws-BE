package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;

import com.ninepaws.backend.services.impl.VietQrPayloadBuilder;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class VietQrPayloadBuilderTest {

  private VietQrPayloadBuilder builder;

  @BeforeEach
  void setUp() {
    builder = new VietQrPayloadBuilder();
  }

  @Test
  @DisplayName(
      "Computes exact EMVCo CRC-16/CCITT-FALSE checksum for standard test vector and VietQR payload")
  void shouldComputeExactCrc16AndBuildEmvCoVietQrPayload() {
    assertThat(builder.computeCrc16CcittFalse("123456789")).isEqualTo("29B1");

    String payload =
        builder.buildPayload(
            "970436", "1029384756", new BigDecimal("370000.00"), "Đỗ Mình Tiến HD Lẩu!");

    assertThat(payload).startsWith("000201010212");
    assertThat(payload).contains("A000000727");
    assertThat(payload).contains("000697043601101029384756");
    assertThat(payload).contains("0208QRIBFTTA");
    assertThat(payload).contains("5303704");
    assertThat(payload).contains("5406370000");
    assertThat(payload).contains("5802VN");
    // Tag 62 -> sub-tag 08 length 19: "Do Minh Tien HD Lau"
    assertThat(payload).contains("0819Do Minh Tien HD Lau");
    assertThat(payload).matches(".*6304[0-9A-F]{4}$");

    String bodyPlusCrcPrefix = payload.substring(0, payload.length() - 4);
    String actualCrc = payload.substring(payload.length() - 4);
    assertThat(actualCrc).isEqualTo(builder.computeCrc16CcittFalse(bodyPlusCrcPrefix));
  }

  @Test
  @DisplayName("Uses static initiation indicator 11 and omits tag 54 when amount is zero or null")
  void shouldBuildStaticPayloadWithoutAmountTagWhenZero() {
    String payload = builder.buildPayload("970436", "1029384756", BigDecimal.ZERO, "   ");

    assertThat(payload).startsWith("000201010211");
    assertThat(payload).contains("53037045802VN6304");
    assertThat(payload).matches(".*6304[0-9A-F]{4}$");

    String spacedAccountPayload =
        builder.buildPayload(" 970 436 ", " 1029 3847 56 ", new BigDecimal("50000"), "Tra tien");
    assertThat(spacedAccountPayload).contains("000697043601101029384756");
  }
}
