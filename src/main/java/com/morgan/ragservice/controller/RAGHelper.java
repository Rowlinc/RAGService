package com.morgan.ragservice.controller;

import com.morgan.ragservice.service.HandBookService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/")
@RequiredArgsConstructor
public class RAGHelper {

    private final HandBookService handBookService;

    @GetMapping("ai-answer/{question}")
    public Mono<String> getAnswer(@PathVariable String question) {
        return handBookService.getAnswer(question);
    }

//    public static class QueryRequest {
//        private String question;
//
//        public String getQuestion() {
//            return question;
//        }
//
//        public void setQuestion(String question) {
//            this.question = question;
//        }
//    }
}