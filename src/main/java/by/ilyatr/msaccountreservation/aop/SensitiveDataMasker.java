package by.ilyatr.msaccountreservation.aop;

import by.ilyatr.msaccountreservation.config.AopProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.time.temporal.Temporal;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class SensitiveDataMasker {

  private final ObjectMapper objectMapper;
  private final String maskValue;
  private final Set<String> normalizedSensitiveFields;

  public SensitiveDataMasker(ObjectMapper objectMapper, AopProperties aopProperties) {
    this.objectMapper = objectMapper;
    AopProperties.Masking masking = aopProperties.getMasking();
    this.maskValue = masking.getMaskValue();
    this.normalizedSensitiveFields = masking.getSensitiveFields().stream()
        .map(SensitiveDataMasker::normalize)
        .collect(Collectors.toUnmodifiableSet());
  }

  public String maskArgument(String paramName, Object value) {
    if (value == null) {
      return "null";
    }
    if (isSensitive(paramName)) {
      return maskValue;
    }
    if (isSimpleValue(value)) {
      return String.valueOf(value);
    }
    try {
      JsonNode root = objectMapper.valueToTree(value);
      maskNode(root);
      return root.toString();
    } catch (Exception ex) {
      return "<" + value.getClass().getSimpleName() + ">";
    }
  }

  public boolean isSensitive(String fieldName) {
    return fieldName != null && normalizedSensitiveFields.contains(normalize(fieldName));
  }

  private void maskNode(JsonNode node) {
    if (node instanceof ObjectNode objectNode) {
      Iterator<Map.Entry<String, JsonNode>> fields = objectNode.fields();
      while (fields.hasNext()) {
        Map.Entry<String, JsonNode> entry = fields.next();
        JsonNode fieldValue = entry.getValue();
        if (isSensitive(entry.getKey()) && fieldValue != null && !fieldValue.isNull()) {
          entry.setValue(TextNode.valueOf(maskValue));
        } else {
          maskNode(fieldValue);
        }
      }
    } else if (node instanceof ArrayNode arrayNode) {
      for (JsonNode element : arrayNode) {
        maskNode(element);
      }
    }
  }

  private boolean isSimpleValue(Object value) {
    return value instanceof CharSequence
           || value instanceof Number
           || value instanceof Boolean
           || value instanceof Character
           || value instanceof UUID
           || value instanceof Enum<?>
           || value instanceof Temporal;
  }

  private static String normalize(String name) {
    return name.replace("_", "").replace("-", "").toLowerCase(Locale.ROOT);
  }
}
