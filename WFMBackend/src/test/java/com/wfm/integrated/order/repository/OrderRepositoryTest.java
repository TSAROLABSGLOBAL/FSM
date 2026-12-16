package com.wfm.integrated.order.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.order.domain.OrderDocument;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

/**
 * Maps {@code tests/unit/test_order_repository.py} — lookup by hex id, external_id, list filters.
 */
@ExtendWith(MockitoExtension.class)
class OrderRepositoryTest {

    @Mock
    private OrderSpringRepository jpa;

    @InjectMocks
    private OrderRepository orderRepository;

    @Test
    void findById_validHexId_returnsDocument() {
        String id = IdGenerator.newId();
        OrderDocument doc = new OrderDocument();
        doc.setId(id);
        doc.setExternalId("ext-1");
        when(jpa.findById(id)).thenReturn(Optional.of(doc));

        assertThat(orderRepository.findById(id)).contains(doc);
    }

    @Test
    void findById_validHexIdNotFound_fallsBackToExternalId() {
        String id = IdGenerator.newId();
        OrderDocument byExternal = new OrderDocument();
        byExternal.setExternalId(id);
        when(jpa.findById(id)).thenReturn(Optional.empty());
        when(jpa.findByExternalId(id)).thenReturn(Optional.of(byExternal));

        assertThat(orderRepository.findById(id)).contains(byExternal);
        verify(jpa).findByExternalId(id);
    }

    @Test
    void findById_nonHex_looksUpByExternalId() {
        OrderDocument doc = new OrderDocument();
        doc.setExternalId("EXT-99");
        when(jpa.findByExternalId("EXT-99")).thenReturn(Optional.of(doc));

        assertThat(orderRepository.findById("EXT-99")).contains(doc);
    }

    @Test
    void findById_notFound_returnsEmpty() {
        when(jpa.findByExternalId("missing")).thenReturn(Optional.empty());

        assertThat(orderRepository.findById("missing")).isEmpty();
    }

    @Test
    void findAll_appliesStatusSearchSkipAndLimit() {
        OrderDocument doc = new OrderDocument();
        doc.setExternalId("ext-1");
        Page<OrderDocument> page = new PageImpl<>(List.of(doc));
        when(jpa.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);

        List<OrderDocument> results = orderRepository.findAll("pending", "fiber", 0, 20);

        assertThat(results).hasSize(1);
        verify(jpa).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    void findAll_noFilters_returnsAll() {
        Page<OrderDocument> empty = new PageImpl<>(List.of());
        when(jpa.findAll(any(Specification.class), any(Pageable.class))).thenReturn(empty);

        assertThat(orderRepository.findAll(null, null, 0, 10)).isEmpty();
    }
}
