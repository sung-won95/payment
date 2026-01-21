package com.study.payment.external.portone;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.study.payment.exception.PortOneApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class PortOneClientTest {

    private PortOneClient portOneClient;
    private MockRestServiceServer mockServer;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();

        RestClient.Builder builder = RestClient.builder()
                .baseUrl("https://api.portone.io")
                .defaultHeader("Authorization", "PortOne test-api-secret")
                .defaultHeader("Content-Type", "application/json");

        mockServer = MockRestServiceServer.bindTo(builder).build();
        portOneClient = new PortOneClient(builder.build(), objectMapper);
    }

    @Test
    @DisplayName("PortOne 클라이언트는 Authorization을 포함한 올바른 요청 헤더를 구성해야 함")
    void testCorrectRequestHeaders() throws Exception {
        // given
        String paymentId = "payment-12345";
        PortOnePaymentRequest request = PortOnePaymentRequest.of(
                "channel-key",
                "Test Order",
                new BigDecimal("10000"),
                "KRW",
                "1234567890123456",
                "25",
                "12",
                "990101",
                "12"
        );

        String responseJson = """
                {
                    "status": "PAID",
                    "id": "payment-12345",
                    "transactionId": "tx-123",
                    "orderName": "Test Order",
                    "amount": {
                        "total": 10000
                    },
                    "currency": "KRW"
                }
                """;

        mockServer.expect(requestTo("https://api.portone.io/payments/payment-12345/instant"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "PortOne test-api-secret"))
                .andExpect(header("Idempotency-Key", paymentId))
                .andExpect(header("Content-Type", "application/json"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        // when
        PortOnePaymentResponse response = portOneClient.createInstantPayment(paymentId, request);

        // then
        mockServer.verify();
        assertThat(response).isNotNull();
        assertThat(response.status()).isEqualTo("PAID");
    }

    @Test
    @DisplayName("결제 생성 요청은 PortOne API에 맞게 올바르게 포맷되어야 함")
    void testPaymentCreationRequestFormat() throws Exception {
        // given
        String paymentId = "payment-67890";
        PortOnePaymentRequest request = PortOnePaymentRequest.of(
                "channel-key-001",
                "Product Purchase",
                new BigDecimal("50000"),
                "KRW",
                "9876543210987654",
                "26",
                "06",
                "850101",
                "34"
        );

        String responseJson = """
                {
                    "status": "PAID",
                    "id": "payment-67890",
                    "transactionId": "tx-456",
                    "orderName": "Product Purchase",
                    "amount": {
                        "total": 50000
                    },
                    "currency": "KRW"
                }
                """;

        mockServer.expect(requestTo("https://api.portone.io/payments/payment-67890/instant"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.channelKey").value("channel-key-001"))
                .andExpect(jsonPath("$.orderName").value("Product Purchase"))
                .andExpect(jsonPath("$.amount.total").value(50000))
                .andExpect(jsonPath("$.currency").value("KRW"))
                .andExpect(jsonPath("$.method.card.credential.number").value("9876543210987654"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        // when
        PortOnePaymentResponse response = portOneClient.createInstantPayment(paymentId, request);

        // then
        mockServer.verify();
        assertThat(response.orderName()).isEqualTo("Product Purchase");
        assertThat(response.amount().total()).isEqualByComparingTo(new BigDecimal("50000"));
    }

    @Test
    @DisplayName("결제 조회는 응답을 올바르게 파싱해야 함")
    void testPaymentRetrievalParsesResponse() throws Exception {
        // given
        String paymentId = "payment-99999";
        String responseJson = """
                {
                    "status": "PAID",
                    "id": "payment-99999",
                    "transactionId": "tx-789",
                    "merchantId": "merchant-001",
                    "storeId": "store-001",
                    "orderName": "Completed Order",
                    "amount": {
                        "total": 25000,
                        "taxFree": 0,
                        "vat": 2500,
                        "supply": 22500,
                        "discount": 0,
                        "paid": 25000,
                        "cancelled": 0,
                        "cancelledTaxFree": 0
                    },
                    "currency": "KRW",
                    "method": {
                        "type": "CARD",
                        "card": {
                            "publisher": "Shinhan Card",
                            "issuer": "Shinhan Card",
                            "brand": "VISA",
                            "type": "CREDIT",
                            "ownerType": "PERSONAL",
                            "bin": "123456",
                            "name": "Shinhan Card",
                            "number": "1234-****-****-5678"
                        }
                    },
                    "channel": {
                        "id": "channel-id",
                        "key": "channel-key",
                        "name": "Test Channel",
                        "pgProvider": "TOSSPAYMENTS",
                        "type": "LIVE"
                    },
                    "customer": {
                        "id": "customer-001",
                        "name": "John Doe",
                        "email": "john@example.com",
                        "phoneNumber": "010-1234-5678"
                    },
                    "paidAt": "2024-01-19T10:30:00+09:00",
                    "pgTxId": "pg-tx-12345"
                }
                """;

        mockServer.expect(requestTo("https://api.portone.io/payments/payment-99999"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "PortOne test-api-secret"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        // when
        PortOnePaymentResponse response = portOneClient.getPayment(paymentId);

        // then
        mockServer.verify();
        assertThat(response).isNotNull();
        assertThat(response.status()).isEqualTo("PAID");
        assertThat(response.id()).isEqualTo("payment-99999");
        assertThat(response.transactionId()).isEqualTo("tx-789");
        assertThat(response.orderName()).isEqualTo("Completed Order");
        assertThat(response.amount().total()).isEqualByComparingTo(new BigDecimal("25000"));
        assertThat(response.amount().paid()).isEqualByComparingTo(new BigDecimal("25000"));
        assertThat(response.method().type()).isEqualTo("CARD");
        assertThat(response.method().card().brand()).isEqualTo("VISA");
        assertThat(response.channel().pgProvider()).isEqualTo("TOSSPAYMENTS");
        assertThat(response.customer().name()).isEqualTo("John Doe");
        assertThat(response.isPaid()).isTrue();
        assertThat(response.isCancelled()).isFalse();
        assertThat(response.isFailed()).isFalse();
    }

    @Test
    @DisplayName("오류 처리는 PortOne API 실패를 PortOneApiException으로 파싱해야 함")
    void testErrorHandlingForApiFailures() {
        // given
        String paymentId = "payment-invalid";
        String errorJson = """
                {
                    "type": "PAYMENT_NOT_FOUND",
                    "message": "Payment with the given ID does not exist"
                }
                """;

        mockServer.expect(requestTo("https://api.portone.io/payments/payment-invalid"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(errorJson));

        // when & then
        assertThatThrownBy(() -> portOneClient.getPayment(paymentId))
                .isInstanceOf(PortOneApiException.class)
                .satisfies(ex -> {
                    PortOneApiException exception = (PortOneApiException) ex;
                    assertThat(exception.getErrorCode()).isEqualTo("PAYMENT_NOT_FOUND");
                    assertThat(exception.getErrorMessage()).isEqualTo("Payment with the given ID does not exist");
                    assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                });

        mockServer.verify();
    }
}
