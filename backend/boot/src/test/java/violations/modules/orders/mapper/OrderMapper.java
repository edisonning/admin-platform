package violations.modules.orders.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.DeleteProvider;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.SelectKey;
import org.apache.ibatis.annotations.Update;
import violations.modules.orders.controller.BadController;
import violations.modules.orders.domain.entity.OrderEntity;
import violations.modules.orders.service.OrderService;

public interface OrderMapper extends BaseMapper<OrderEntity> {
    OrderEntity findByFilter(String customFilter);
    OrderService reversedService();
    BadController reversedController();

    @Select("select 1") int inline();
    @SelectKey(statement = "select 1", keyProperty = "id", before = true, resultType = int.class) int key();
    @Update("update a set b=1") @Update(value = "update a set b=2", databaseId = "mysql") int repeated();
    @DeleteProvider(type = OrderMapper.class, method = "sql") int provider();
    @DeleteProvider(type = OrderMapper.class, method = "sql")
    @DeleteProvider(type = OrderMapper.class, method = "sql", databaseId = "mysql") int repeatedProvider();
}
