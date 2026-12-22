package violations.modules.billing.service;

import violations.modules.billing.domain.dto.BillDTO;
import violations.modules.orders.service.OrderService;

public interface BillingService {
    BillDTO bill(OrderService orders);
}
