package violations.modules.orders.domain.vo;

import violations.modules.billing.domain.dto.BillDTO;

import java.util.List;
import java.util.Map;

public record OrderSummary(Map<String, List<BillDTO>> bills) {}
