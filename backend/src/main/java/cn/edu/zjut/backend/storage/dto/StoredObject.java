package cn.edu.zjut.backend.storage.dto;

import java.io.InputStream;

/**
 * 对象存储读取结果，包含需要由调用方关闭的输入流。
 */
public record StoredObject(InputStream stream, long size, String contentType) {
}
