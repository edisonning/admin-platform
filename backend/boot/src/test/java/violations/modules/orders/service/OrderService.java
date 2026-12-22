package violations.modules.orders.service;

import violations.modules.billing.domain.dto.BillDTO;
import violations.modules.billing.service.BillingService;

public interface OrderService {
    BillDTO submit(BillingService billing);
}
