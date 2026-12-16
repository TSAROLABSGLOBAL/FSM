package com.wfm.integrated.order.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.order.domain.OrderDocument;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

@Repository
public class OrderRepository {

    private final OrderSpringRepository jpa;

    public OrderRepository(OrderSpringRepository jpa) {
        this.jpa = jpa;
    }

    public Optional<OrderDocument> findById(String orderId) {
        if (IdGenerator.isValidId(orderId)) {
            Optional<OrderDocument> byId = jpa.findById(orderId);
            if (byId.isPresent()) {
                return byId;
            }
        }
        return jpa.findByExternalId(orderId);
    }

    public OrderDocument save(OrderDocument doc) {
        if (doc.getId() == null || doc.getId().isBlank()) {
            doc.setId(IdGenerator.newId());
        }
        return jpa.save(doc);
    }

    public List<OrderDocument> findAll(String status, String search, int skip, int limit) {
        Specification<OrderDocument> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null && !status.isBlank()) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("externalId")), pattern),
                        cb.like(cb.lower(root.get("description")), pattern),
                        cb.like(cb.lower(root.get("customerId")), pattern)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        int fetchSize = skip + Math.max(limit, 1);
        Sort sort = Sort.by(Sort.Direction.DESC, "createdAt");
        List<OrderDocument> batch = jpa.findAll(spec, PageRequest.of(0, fetchSize, sort)).getContent();
        if (batch.size() <= skip) {
            return List.of();
        }
        return batch.subList(skip, Math.min(skip + limit, batch.size()));
    }
}
