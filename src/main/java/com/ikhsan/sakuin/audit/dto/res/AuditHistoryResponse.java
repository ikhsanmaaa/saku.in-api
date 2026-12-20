package com.ikhsan.sakuin.audit.dto.res;

import java.util.List;

public record AuditHistoryResponse(List<AuditLogResponse> items, String nextCursor) {
}
