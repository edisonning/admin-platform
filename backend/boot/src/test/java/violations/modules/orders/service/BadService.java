package violations.modules.orders.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.spring.service.IService;
import org.apache.ibatis.session.SqlSession;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import violations.modules.orders.controller.BadController;
import violations.modules.orders.domain.entity.OrderEntity;
import violations.modules.orders.mapper.OrderMapper;

import java.util.Collection;
import java.util.List;
import java.util.function.Function;

public class BadService {
    BadController controller;
    RedisTemplate<String, String> redis;
    StringRedisTemplate strings;
    ValueOperations<String, String> operations;
    JdbcTemplate jdbc;
    SqlSession session;
    QueryWrapper<OrderEntity> wrapper;
    IService<OrderEntity> genericService;

    void forbidden(OrderMapper mapper) { mapper.selectCount(null); }
    Function<Collection<Long>, List<OrderEntity>> reference(OrderMapper mapper) { return mapper::selectByIds; }
    void allowedCrud(OrderMapper mapper, OrderEntity entity) {
        mapper.insert(entity);
        mapper.selectById(1L);
        mapper.updateById(entity);
        mapper.deleteById(1L);
    }
    OrderEntity customXml(OrderMapper mapper) { return mapper.findByFilter("custom"); }
}
