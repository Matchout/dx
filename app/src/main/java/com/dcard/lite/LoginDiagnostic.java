package com.dcard.lite;

import java.io.IOException;

/** Only fixed labels and numerical HTTP status codes may reach the login trace. */
final class LoginDiagnostic {
    enum Stage {
        PREPARE("A0 准备授权"), START("A1 请在下方登录"), READY("A2 等待网页授权"),
        INIT("A3 无法初始化登录"), NAV("W1 已阻止未知跳转"), WEB("W2 登录页加载失败"),
        URL_ONLY("W3 仅支持链接回调"), BRIDGE("B1 网页消息回调"), URL("B2 链接回调"),
        INVALID("B3 回调格式不正确"), STATE("B4 登录状态不匹配"), ORIGIN("B5 回调来源不匹配"),
        NO_STATE("B6 兼容旧版无状态消息"), DENIED("B7 授权已取消或被拒绝"),
        EXCHANGE("T0 正在验证登录"), CLIENT("T1 客户端认证失败"), GRANT("T2 授权码失效"),
        SCOPE("T3 授权范围被拒绝"), SERVER("T4 服务端拒绝请求"), RESPONSE("T5 登录响应不完整"),
        NETWORK("T6 网络连接失败"), TIMEOUT("T7 网络超时"), TLS("T8 安全连接失败"),
        STORE("K1 无法加密保存登录信息"), OTHER("T9 登录失败，请重新登录");
        final String text;
        Stage(String text) { this.text = text; }
    }

    static final class Failure extends IOException {
        final Stage stage;
        final int http;
        Failure(Stage stage, int http) {
            super(label(stage, http));
            this.stage = stage;
            this.http = http;
        }
    }

    static Stage classify(String reason) {
        if ("invalid_client".equals(reason)) return Stage.CLIENT;
        if ("invalid_grant".equals(reason)) return Stage.GRANT;
        if ("invalid_scope".equals(reason)) return Stage.SCOPE;
        return Stage.SERVER;
    }

    static String label(Stage stage, int http) {
        return stage.text + (http >= 100 && http < 600 ? " · HTTP " + http : "");
    }

    static String failure(Exception error) {
        if (error instanceof Failure f) return label(f.stage, f.http);
        if (error instanceof java.net.SocketTimeoutException) return Stage.TIMEOUT.text;
        if (error instanceof javax.net.ssl.SSLException) return Stage.TLS.text;
        if (error instanceof IOException) return Stage.NETWORK.text;
        return Stage.OTHER.text;
    }
}
