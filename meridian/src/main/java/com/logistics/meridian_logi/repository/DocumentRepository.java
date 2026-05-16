package com.logistics.meridian_logi.repository;


import org.springframework.data.jpa.repository.JpaRepository;
// import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;
import com.logistics.meridian_logi.model.DocumentMetadata;


@Repository
public interface DocumentRepository extends JpaRepository<DocumentMetadata, Long>, JpaSpecificationExecutor<DocumentMetadata> {

}