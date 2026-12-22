package com.example.fixture;

import cn.dev33.satoken.annotation.SaIgnore;
import com.example.admin.common.error.CommonErrorCode;
import com.example.admin.common.exception.BusinessException;
import com.example.admin.common.result.PageResult;
import com.example.admin.common.result.Result;
import com.example.admin.framework.web.filter.TraceIdFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@SaIgnore
@RestController
@RequestMapping("/api/v1/fixture")
public class ContractFixture {
    public record Item(Long id, BigInteger serial, LocalDate day, LocalDateTime createdAt, Instant at) {}
    public record Input(@NotBlank String name, LocalDateTime createdAt) {}

    @GetMapping("/conflict")
    public void conflict() {
        throw new BusinessException(CommonErrorCode.CONFLICT);
    }

    @GetMapping("/client-error/{status}")
    public void clientError(@PathVariable int status) {
        throw new ResponseStatusException(HttpStatusCode.valueOf(status));
    }

    @GetMapping("/failure")
    public void fail() {
        throw new IllegalStateException("database password: secret",
                new IllegalArgumentException("Bearer fixture-cause-token"));
    }

    @GetMapping
    public Result<PageResult<Item>> page() {
        var item = new Item(Long.MAX_VALUE, new BigInteger("1234567890123456789012345"),
                LocalDate.of(2026, 1, 2), LocalDateTime.of(2026, 1, 2, 3, 4, 5),
                Instant.parse("2026-01-02T03:04:05Z"));
        return Result.success(new PageResult<>(List.of(item), 120L, 1, 20), TraceIdFilter.current());
    }

    @PostMapping
    public Result<Input> echo(@Valid @RequestBody Input input) {
        return Result.success(input, TraceIdFilter.current());
    }
}
