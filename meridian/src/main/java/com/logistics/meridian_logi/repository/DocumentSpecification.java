package com.logistics.meridian_logi.repository;

import com.logistics.meridian_logi.model.DocumentMetadata;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;

public class DocumentSpecification {

    public static Specification<DocumentMetadata> filterDocuments(String query, String status) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (status != null && !status.trim().isEmpty() && !status.equalsIgnoreCase("ALL")) {
                predicates.add(cb.equal(root.get("status"), status));
            }

            if (query != null && !query.trim().isEmpty()) {
                String likePattern = "%" + query.toLowerCase() + "%";
                
                // Search in fileName, rawMarkdown, and normalizedJson (which contains bolNumber, carrierName, etc.)
                Predicate fileNameMatch = cb.like(cb.lower(root.get("fileName")), likePattern);
                Predicate markdownMatch = cb.like(cb.lower(root.get("rawMarkdown")), likePattern);
                Predicate jsonMatch = cb.like(cb.lower(root.get("normalizedJson")), likePattern);
                
                predicates.add(cb.or(fileNameMatch, markdownMatch, jsonMatch));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
