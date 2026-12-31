package com.traveldna.backend.repository;
import java.util.UUID;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
@Repository @RequiredArgsConstructor
public class AttachmentContentRepository {
    private final JdbcClient jdbc;
    public void insert(UUID id,byte[] data) {
        jdbc.sql("insert into traveldna.attachment_content(attachment_id,data) values (:id,:data)").param("id",id).param("data",data).update();
    }
    public Optional<byte[]> read(UUID id) {
        return jdbc.sql("select data from traveldna.attachment_content where attachment_id=:id").param("id",id).query((row,index)->row.getBytes("data")).optional();
    }
}
