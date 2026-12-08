package com.example.transaction.controller;

import com.example.transaction.dto.AccountDto;
import com.example.transaction.dto.TransferRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final RestTemplate restTemplate;

    @Value("${account.service.url}")
    private String accountServiceUrl;

    public TransactionController(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    @PostMapping("/transfer")
    public ResponseEntity<Map<String, Object>> transfer(@RequestBody TransferRequest request) {
        Map<String, Object> response = new LinkedHashMap<>();

        if (request.getFromAccountNumber() == null || request.getFromAccountNumber().isBlank()) {
            response.put("status", "FAILED");
            response.put("message", "Tài khoản nguồn không được để trống");
            return ResponseEntity.badRequest().body(response);
        }

        if (request.getAmount() == null || request.getAmount().signum() <= 0) {
            response.put("status", "FAILED");
            response.put("message", "Số tiền chuyển phải lớn hơn 0");
            return ResponseEntity.badRequest().body(response);
        }

        // Gọi nội bộ sang account-service qua Docker DNS: http://account-service:8080/api/accounts/number/{accountNumber}
        String checkUrl = accountServiceUrl + "/api/accounts/number/" + request.getFromAccountNumber();

        try {
            ResponseEntity<AccountDto> accountRes = restTemplate.getForEntity(checkUrl, AccountDto.class);
            AccountDto sourceAccount = accountRes.getBody();

            if (sourceAccount == null) {
                response.put("status", "FAILED");
                response.put("message", "Không tìm thấy tài khoản nguồn: " + request.getFromAccountNumber());
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
            }

            if (sourceAccount.getBalance().compareTo(request.getAmount()) < 0) {
                response.put("status", "FAILED");
                response.put("message", "Số dư tài khoản nguồn không đủ để thực hiện giao dịch");
                response.put("currentBalance", sourceAccount.getBalance());
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
            }

            // Cập nhật trừ tiền tài khoản nguồn
            sourceAccount.setBalance(sourceAccount.getBalance().subtract(request.getAmount()));
            String updateUrl = accountServiceUrl + "/api/accounts/" + sourceAccount.getId();
            restTemplate.put(updateUrl, sourceAccount);

            response.put("transactionId", UUID.randomUUID().toString());
            response.put("status", "SUCCESS");
            response.put("message", "Chuyển tiền thành công");
            response.put("fromAccountNumber", sourceAccount.getAccountNumber());
            response.put("fromOwnerName", sourceAccount.getOwnerName());
            response.put("toAccountNumber", request.getToAccountNumber());
            response.put("amount", request.getAmount());
            response.put("description", request.getDescription());
            response.put("timestamp", LocalDateTime.now());

            return ResponseEntity.ok(response);

        } catch (HttpClientErrorException.NotFound e) {
            response.put("status", "FAILED");
            response.put("message", "Tài khoản nguồn không tồn tại trên hệ thống: " + request.getFromAccountNumber());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
        } catch (Exception e) {
            response.put("status", "ERROR");
            response.put("message", "Lỗi kết nối nội bộ tới account-service: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
}
