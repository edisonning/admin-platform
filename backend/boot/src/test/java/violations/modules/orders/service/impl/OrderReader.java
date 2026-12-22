package violations.modules.orders.service.impl;

import violations.modules.orders.domain.entity.OrderEntity;
import violations.modules.orders.mapper.OrderMapper;

class OrderReader {
    OrderEntity load(OrderMapper mapper) {
        return mapper.selectById(1L);
    }
}
