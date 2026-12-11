package com.example.moysklad.api.client;

import com.example.moysklad.api.client.dto.RemapCustomerOrderDetailsDto;
import com.example.moysklad.api.client.dto.RemapCustomerOrderDto;
import com.example.moysklad.api.client.dto.RemapCustomerOrderResponseDto;
import com.example.moysklad.api.client.dto.RemapMetaDto;
import com.example.moysklad.api.client.dto.RemapMetaRefDto;
import com.example.moysklad.api.client.dto.RemapOrderPositionDto;
import com.example.moysklad.api.client.dto.RemapOrderPositionRow;
import com.example.moysklad.api.config.MoyskladProperties;
import com.example.moysklad.api.exception.MoyskladApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Tests for {@link CustomerOrderClient}: creation, reading and positions.
 */
class CustomerOrderClientTest {

    private static final String BASE_URL = "https://api.moysklad.ru/api/remap/1.2";

    private RestClient.Builder restClientBuilder;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        restClientBuilder = RestClient.builder();
        server = MockRestServiceServer.bindTo(restClientBuilder).build();
    }

    @Test
    void createCustomerOrder_postsPayloadAndReturnsCreatedOrder() {
        server.expect(requestTo(BASE_URL + "/entity/customerorder"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.organization.meta.type").value("organization"))
                .andExpect(jsonPath("$.agent.meta.href")
                        .value(BASE_URL + "/entity/counterparty/agent-1"))
                .andExpect(jsonPath("$.positions[0].assortment.meta.type").value("product"))
                .andRespond(withSuccess("""
                        {"id":"order-1","name":"00001","sum":1000.0}
                        """, MediaType.APPLICATION_JSON));

        RemapCustomerOrderDto payload = new RemapCustomerOrderDto(
                new RemapMetaRefDto(new RemapMetaDto(
                        BASE_URL + "/entity/organization/org-1", "organization", "application/json")),
                new RemapMetaRefDto(new RemapMetaDto(
                        BASE_URL + "/entity/counterparty/agent-1", "counterparty", "application/json")),
                List.of(new RemapOrderPositionDto(
                        new BigDecimal("2"),
                        new BigDecimal("500.00"),
                        new RemapMetaRefDto(new RemapMetaDto(
                                BASE_URL + "/entity/product/p-1", "product", "application/json")))));

        RemapCustomerOrderResponseDto created = client().createCustomerOrder(payload);

        assertThat(created.id()).isEqualTo("order-1");
        assertThat(created.name()).isEqualTo("00001");
        assertThat(created.sum()).isEqualByComparingTo("1000.0");
        server.verify();
    }

    @Test
    void createCustomerOrder_httpError_throwsMoyskladApiExceptionWithDetails() {
        server.expect(requestTo(BASE_URL + "/entity/customerorder"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"errors":[{"code":3004,"message":"bad request"}]}
                                """));

        RemapCustomerOrderDto payload = new RemapCustomerOrderDto(
                new RemapMetaRefDto(new RemapMetaDto(
                        BASE_URL + "/entity/organization/org-1", "organization", "application/json")),
                new RemapMetaRefDto(new RemapMetaDto(
                        BASE_URL + "/entity/counterparty/agent-1", "counterparty", "application/json")),
                List.of());

        assertThatThrownBy(() -> client().createCustomerOrder(payload))
                .isInstanceOf(MoyskladApiException.class)
                .hasMessageContaining("400")
                .hasMessageContaining("3004");
    }

    @Test
    void findCustomerOrder_returnsOrderWithState_whenFound() {
        server.expect(requestTo(BASE_URL + "/entity/customerorder/order-1?expand=state"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":"order-1","name":"003","sum":113184.0,"applicable":true,
                         "created":"2026-12-11 02:44:43.463","state":{"name":"Новый"}}
                        """, MediaType.APPLICATION_JSON));

        Optional<RemapCustomerOrderDetailsDto> order = client().findCustomerOrder("order-1");

        assertThat(order).isPresent();
        RemapCustomerOrderDetailsDto details = order.orElseThrow();
        assertThat(details.name()).isEqualTo("003");
        assertThat(details.applicable()).isTrue();
        assertThat(details.state().name()).isEqualTo("Новый");
        server.verify();
    }

    @Test
    void findCustomerOrder_returnsEmpty_whenNotFound() {
        server.expect(requestTo(BASE_URL + "/entity/customerorder/missing?expand=state"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"errors":[{"code":1021,"error":"not found"}]}
                                """));

        assertThat(client().findCustomerOrder("missing")).isEmpty();
        server.verify();
    }

    @Test
    void getCustomerOrderPositions_mapsRows() {
        server.expect(requestTo(BASE_URL + "/entity/customerorder/order-1/positions?limit=1000"))
                .andRespond(withSuccess("""
                        {"rows":[{"quantity":2.0,"price":44249.23,"assortment":{"meta":{
                          "href":"https://api.moysklad.ru/api/remap/1.2/entity/product/p-1",
                          "type":"product","mediaType":"application/json"}}}]}
                        """, MediaType.APPLICATION_JSON));

        List<RemapOrderPositionRow> rows = client().getCustomerOrderPositions("order-1");

        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.quantity()).isEqualByComparingTo("2");
            assertThat(row.price()).isEqualByComparingTo("44249.23");
        });
        server.verify();
    }

    private CustomerOrderClient client() {
        return new CustomerOrderClient(
                new MoyskladProperties("test-token", BASE_URL, 1000),
                restClientBuilder);
    }
}
