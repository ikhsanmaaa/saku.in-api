package com.ikhsan.sakuin.transaction.dto.res;

import java.util.List;

public record TransactionHistoryResponse(List<TransactionResponse> items, String nextCursor) {
}
