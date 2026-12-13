package com.ninepaws.backend.services.impl;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;
import org.springframework.stereotype.Component;

@Component
public class VietQrPayloadBuilder {

  private static final String NAPAS_GUID = "A000000727";
  private static final String SERVICE_CODE_TO_ACCOUNT = "QRIBFTTA";
  private static final String CURRENCY_VND = "704";
  private static final String COUNTRY_VN = "VN";
  private static final int MAX_ADD_INFO_LENGTH = 50;

  public String buildPayload(
      String bankBin, String accountNo, BigDecimal amount, String transferMessage) {
    String cleanBin = bankBin == null ? "" : bankBin.trim().replaceAll("\\s+", "");
    String cleanAccount = accountNo == null ? "" : accountNo.trim().replaceAll("\\s+", "");
    boolean hasPositiveAmount = amount != null && amount.compareTo(BigDecimal.ZERO) > 0;

    StringBuilder sb = new StringBuilder();
    sb.append(tlv("00", "01"));
    sb.append(tlv("01", hasPositiveAmount ? "12" : "11"));

    String bankInfo = tlv("00", cleanBin) + tlv("01", cleanAccount);
    String vietQrConsumerAccount =
        tlv("00", NAPAS_GUID) + tlv("01", bankInfo) + tlv("02", SERVICE_CODE_TO_ACCOUNT);
    sb.append(tlv("38", vietQrConsumerAccount));

    sb.append(tlv("53", CURRENCY_VND));
    if (hasPositiveAmount) {
      String amountText =
          amount.remainder(BigDecimal.ONE).compareTo(BigDecimal.ZERO) == 0
              ? amount.toBigInteger().toString()
              : amount.stripTrailingZeros().toPlainString();
      sb.append(tlv("54", amountText));
    }
    sb.append(tlv("58", COUNTRY_VN));

    String cleanMessage = sanitizeAscii(transferMessage, MAX_ADD_INFO_LENGTH);
    if (!cleanMessage.isEmpty()) {
      sb.append(tlv("62", tlv("08", cleanMessage)));
    }

    sb.append("6304");
    String crc = computeCrc16CcittFalse(sb.toString());
    sb.append(crc);
    return sb.toString();
  }

  public String sanitizeAscii(String text, int maxLength) {
    if (text == null || text.isBlank() || maxLength <= 0) {
      return "";
    }
    String normalized =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
            .replace('đ', 'd')
            .replace('Đ', 'D')
            .replaceAll("[^A-Za-z0-9 ]", " ")
            .replaceAll("\\s+", " ")
            .trim();
    if (normalized.length() <= maxLength) {
      return normalized;
    }
    return normalized.substring(0, maxLength).trim();
  }

  public String computeCrc16CcittFalse(String input) {
    int crc = 0xFFFF;
    byte[] bytes = input.getBytes(StandardCharsets.US_ASCII);
    for (byte b : bytes) {
      crc ^= ((b & 0xFF) << 8);
      for (int bit = 0; bit < 8; bit++) {
        if ((crc & 0x8000) != 0) {
          crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
        } else {
          crc = (crc << 1) & 0xFFFF;
        }
      }
    }
    return String.format(Locale.ROOT, "%04X", crc);
  }

  private String tlv(String tag, String value) {
    return String.format(Locale.ROOT, "%s%02d%s", tag, value.length(), value);
  }
}
