package com.krikbuzz.common;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
@RestControllerAdvice
public class ApiExceptionHandler {
 @ExceptionHandler(ResponseStatusException.class) ResponseEntity<?> handle(ResponseStatusException e) { int status=e.getStatusCode().value();String reason=e.getReason()==null?"Request failed":e.getReason();String code=status==401?"UNAUTHORIZED":status==403?"FORBIDDEN":status==404?"NOT_FOUND":status==422?"BLOCKED":status==429?"RATE_LIMITED":status==409?(reason.startsWith("DUPLICATE")?"DUPLICATE":reason.startsWith("LOCKED")?"LOCKED":"CONFLICT"):status==400?"BAD_REQUEST":"ERROR";var response=ResponseEntity.status(e.getStatusCode());if(status==429)response.header(HttpHeaders.RETRY_AFTER,"10");return response.body(Map.of("error",code,"message",reason)); }
 @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class) ResponseEntity<?> conflict(Exception e) { return ResponseEntity.status(409).body(Map.of("error","CONFLICT","message","Email already exists")); }
}
