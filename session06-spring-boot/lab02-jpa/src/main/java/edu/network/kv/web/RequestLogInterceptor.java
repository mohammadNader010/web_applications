package edu.network.kv.web;

import edu.network.kv.config.KvProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Runs inside DispatcherServlet, around every controller call (see Session 05, slide 45).
 *   preHandle       before the controller: return false = stop the request here
 *   afterCompletion after the response is written, even after an exception
 *
 * One bean, called by every Tomcat worker thread at once: no fields that change.
 * Per-request data goes into the request itself (setAttribute).
 */
@Component
public class RequestLogInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(RequestLogInterceptor.class);
    private static final String START = "kv.start";

    private final KvProperties props;

    public RequestLogInterceptor(KvProperties props) {
        this.props = props;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute(START, System.nanoTime());
        response.setHeader("X-Served-By", props.nodeName());    // which server answered (Step 4)
        return true;                                            // continue to the controller
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        long ms = (System.nanoTime() - (long) request.getAttribute(START)) / 1_000_000;
        log.info("{} {} -> {} in {} ms  client={}:{}  thread={}",
                request.getMethod(), request.getRequestURI(), response.getStatus(), ms,
                request.getRemoteAddr(), request.getRemotePort(), Thread.currentThread().getName());
    }
}
