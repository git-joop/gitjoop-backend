package com.gitjoop.mail.send;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

record UnsubscribeLinks(String pageUrl, Map<String, String> headers) {

    static UnsubscribeLinks of(String publicBaseUrl, String unsubscribeToken) {
        String token = URLEncoder.encode(unsubscribeToken, StandardCharsets.UTF_8);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(
                DailyMailService.LIST_UNSUBSCRIBE, "<" + publicBaseUrl + "/unsubscribe/one-click?token=" + token + ">");
        headers.put(DailyMailService.LIST_UNSUBSCRIBE_POST, DailyMailService.ONE_CLICK);
        return new UnsubscribeLinks(publicBaseUrl + "/unsubscribe?token=" + token, headers);
    }
}
