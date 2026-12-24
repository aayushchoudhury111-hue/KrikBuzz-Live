package com.krikbuzz.common;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
@RestControllerAdvice
public class ApiExceptionHandler {
 @ExceptionHandler(ResponseStatusException.class) ResponseEntity<?> handle(ResponseStatusException e) { String code=e.getStatusCode().value()==401?"UNAUTHORIZED":e.getStatusCode().value()==403?"FORBIDDEN":e.getStatusCode().value()==404?"NOT_FOUND":"BAD_REQUEST"; return ResponseEntity.status(e.getStatusCode()).body(Map.of("error",code,"message",e.getReason()==null?code:e.getReason())); }
 @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class) ResponseEntity<?> conflict(Exception e) { return ResponseEntity.status(409).body(Map.of("error","CONFLICT","message","Email already exists")); }
}
