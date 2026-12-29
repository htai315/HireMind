package com.hiremind.modules.ai.api;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class SearchModels {
    public static final String ENCODER="minilm-e8f8c211226b894fcb81acc59f3b34ba3efd5f42-onnx17-mean-l2-384-nfc96-v1";
    public static final String RANKER="mmarco-1427fd652930e4ba29e8149678df786c240d8825-onnx17-256-v1";
    private final RestClient client;

    public SearchModels(@Value("${AI_BASE_URL:http://ai:8000}") String url,
                        @Value("${HM_SEARCH_TIMEOUT_MS:3500}") int timeout) {
        var factory=new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(750);
        factory.setReadTimeout(timeout);
        client=RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    record Batch(String model_key,List<float[]> vectors) {}
    record Ranking(String model_key,List<Double> scores) {}

    public List<float[]> embed(List<String> texts) {
        var b=client.post().uri("/internal/embeddings")
            .body(Map.of("model_key",ENCODER,"texts",texts)).retrieve().body(Batch.class);
        if(b==null || !ENCODER.equals(b.model_key()) || b.vectors()==null || b.vectors().size()!=texts.size())
            throw new IllegalArgumentException("Invalid encoder response");
        for(float[] v:b.vectors()) validate(v);
        return b.vectors();
    }

    public static void validate(float[] v) {
        if(v==null || v.length!=384) throw new IllegalArgumentException("Invalid dimension");
        double sum=0;
        for(float f:v) sum+=(double)f*f;
        if(!Double.isFinite(sum) || Math.abs(sum-1)>0.0001) throw new IllegalArgumentException("Invalid vector");
    }

    public List<Double> scores(String query,List<String> passages) {
        var r=client.post().uri("/internal/rerank")
            .body(Map.of("model_key",RANKER,"query",query,"passages",passages)).retrieve().body(Ranking.class);
        if(r==null || !RANKER.equals(r.model_key()) || r.scores()==null || r.scores().size()!=passages.size()
            || r.scores().stream().anyMatch(x->x==null||!Double.isFinite(x)))
            throw new IllegalArgumentException("Invalid ranker response");
        return r.scores();
    }
}
