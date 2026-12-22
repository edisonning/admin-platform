package violations.modules.orders.tools;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import violations.modules.orders.domain.entity.OrderEntity;

class GenericAccess {
    OrderEntity load(BaseMapper<OrderEntity> mapper) {
        return mapper.selectById(1L);
    }
}
