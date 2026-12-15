package com.viegym.backend.dataset;

/** Lỗi làm hỏng cả lô (mã tham chiếu lạ, file sai cấu trúc): rollback toàn bộ dataset, batch FAILED. */
public class DatasetImportException extends RuntimeException {
    public DatasetImportException(String message) {
        super(message);
    }
}
