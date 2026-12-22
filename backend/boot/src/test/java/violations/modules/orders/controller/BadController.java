package violations.modules.orders.controller;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import violations.modules.billing.service.BillingService;
import violations.modules.orders.domain.entity.OrderEntity;
import violations.modules.orders.mapper.OrderMapper;
import violations.modules.orders.service.BadService;

import java.util.List;
import java.util.Map;

@Transactional
public class BadController {
    OrderMapper mapper;
    BadService implementation;
    BillingService foreignService;

    @Transactional
    @PostMapping
    public boolean missingDelegation() { return true; }

    public String directBusiness(PasswordEncoder encoder) { return encoder.encode("example"); }

    public List<Map<String, OrderEntity>> leakedReturn() { return null; }
    public void leakedParameter(List<List<? extends OrderEntity>> input) {}
}
