package cn.edu.zjut.backend.document.dto;

import java.io.InputStream;

/**
 * 文件下载响应数据，输入流由 Controller 负责关闭。
 */
public record DocumentDownload(
        String fileName,
        String contentType,
        long contentLength,
        InputStream inputStream) {
}
