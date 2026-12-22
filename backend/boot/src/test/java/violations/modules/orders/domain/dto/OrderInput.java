package violations.modules.orders.domain.dto;

import violations.modules.orders.domain.entity.OrderEntity;

import java.util.List;
import java.util.Map;

public record OrderInput(Map<String, List<? extends OrderEntity[]>> rows) {}
