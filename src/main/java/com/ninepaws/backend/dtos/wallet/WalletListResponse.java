package com.ninepaws.backend.dtos.wallet;

import java.math.BigDecimal;
import java.util.List;

public record WalletListResponse(
    BigDecimal totalBalance, int totalCount, List<WalletResponse> wallets) {}
