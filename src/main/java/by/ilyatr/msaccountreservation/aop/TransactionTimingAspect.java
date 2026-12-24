package by.ilyatr.msaccountreservation.aop;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE-10)
@ConditionalOnProperty(
    prefix = "app.aop.transaction-timing",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true
)
@RequiredArgsConstructor
public class TransactionTimingAspect {

  public static final String TRANSACTION_DURATION_METRIC = "app.transaction.duration";
  public static final String OUTCOME_SUCCESS = "success";
  public static final String OUTCOME_ROLLBACK = "rollback";
  private final MeterRegistry meterRegistry;


  @Around("within(by.ilyatr.msaccountreservation..*) &&" +
          "(@annotation(org.springframework.transaction.annotation.Transactional) ||" +
          "@within(org.springframework.transaction.annotation.Transactional))")
  public Object measureTransaction(ProceedingJoinPoint joinPoint) throws Throwable{
    String className = joinPoint.getTarget().getClass().getSimpleName();
    String methodName = joinPoint.getSignature().getName();
    Timer.Sample sample = Timer.start(meterRegistry);
    String outcome = OUTCOME_SUCCESS;
    Throwable failure = null;
    try {
      return joinPoint.proceed();
    }catch (Throwable ex){
      failure = ex;
      outcome = shouldRollback(joinPoint, ex) ? OUTCOME_ROLLBACK : OUTCOME_SUCCESS;
      throw ex;
    } finally {
      Timer timer = Timer.builder(TRANSACTION_DURATION_METRIC)
          .description("Execution time of @Transactional methods")
          .tag("class", className)
          .tag("method", methodName)
          .tag("outcome", outcome)
          .register(meterRegistry);
      long durationMs = TimeUnit.NANOSECONDS.toMillis(sample.stop(timer));

      if (OUTCOME_ROLLBACK.equals(outcome)) {
        log.warn(
            "Transaction finished: class={}, method={}, outcome={}, durationMs={}, exception={}",
            className,
            methodName,
            outcome,
            durationMs,
            failure != null ? failure.getClass().getSimpleName() : "unknown"
        );
      } else {
        log.info(
            "Transaction finished: class={}, method={}, outcome={}, durationMs={}",
            className,
            methodName,
            outcome,
            durationMs
        );
      }
    }
  }

  private boolean shouldRollback(ProceedingJoinPoint joinPoint, Throwable ex){
    Transactional transactional = findTransactional(joinPoint);
    if (transactional != null){
      for (Class<? extends Throwable> noRollbackType : transactional.noRollbackFor()){
        if (noRollbackType.isInstance(ex)){
          return false;
        }
      }
      for (Class<? extends Throwable> rollbackType: transactional.rollbackFor()){
        if (rollbackType.isInstance(ex)){
          return true;
        }
      }
    }
    return ex instanceof RuntimeException || ex instanceof Error;
  }

  private Transactional findTransactional(ProceedingJoinPoint joinPoint){
    if (joinPoint.getSignature() instanceof MethodSignature signature){
      Method method = signature.getMethod();
      Transactional onMethod = AnnotatedElementUtils.findMergedAnnotation(method, Transactional.class);
      if (onMethod != null){
        return onMethod;
      }
    }
    return AnnotatedElementUtils.findMergedAnnotation(joinPoint.getTarget().getClass(), Transactional.class);
  }
}
