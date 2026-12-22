package violations.modules.orders.tools;

import violations.modules.orders.domain.entity.OrderEntity;
import violations.modules.orders.mapper.OrderMapper;

class UnlayeredAccess {
    OrderEntity load(OrderMapper mapper) {
        return mapper.selectById(1L);
    }
}
