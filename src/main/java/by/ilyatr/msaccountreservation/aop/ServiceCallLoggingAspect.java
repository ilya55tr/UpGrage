package by.ilyatr.msaccountreservation.aop;

import java.util.StringJoiner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Slf4j
@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 20)
@ConditionalOnProperty(
    prefix = "app.aop.service-logging",
    name = "enabled",
    havingValue = "true"
)
@RequiredArgsConstructor
public class ServiceCallLoggingAspect {

  private final SensitiveDataMasker sensitiveDataMasker;

  @Before("within(by.ilyatr.msaccountreservation..*) && ("
          + "@annotation(by.ilyatr.msaccountreservation.annotation.LogServiceCall) || "
          + "@within(by.ilyatr.msaccountreservation.annotation.LogServiceCall) || "
          + "@annotation(org.springframework.transaction.annotation.Transactional) || "
          + "@within(org.springframework.transaction.annotation.Transactional))")
  public void logServiceCall(JoinPoint joinPoint) {
    if (!log.isInfoEnabled()) {
      return;
    }
    try {
      String className = joinPoint.getTarget().getClass().getSimpleName();
      String methodName = joinPoint.getSignature().getName();
      String formattedArgs = formatArguments(joinPoint);
      log.info("Service call: class={}, method={}, args=[{}]", className, methodName, formattedArgs);
    } catch (Exception ex) {
      log.debug("Failed to log service call for {}", joinPoint.getSignature().toShortString(), ex);
    }
  }

  private String formatArguments(JoinPoint joinPoint) {
    Object[] args = joinPoint.getArgs();
    if (args == null || args.length == 0) {
      return "";
    }
    String[] paramNames = joinPoint.getSignature() instanceof MethodSignature signature
        ? signature.getParameterNames()
        : null;

    StringJoiner joiner = new StringJoiner(", ");
    for (int i = 0; i < args.length; i++) {
      String paramName = (paramNames != null && i < paramNames.length && paramNames[i] != null)
          ? paramNames[i]
          : "arg" + i;
      String maskedValue = sensitiveDataMasker.maskArgument(paramName, args[i]);
      joiner.add(paramName + "=" + maskedValue);
    }
    return joiner.toString();
  }
}
