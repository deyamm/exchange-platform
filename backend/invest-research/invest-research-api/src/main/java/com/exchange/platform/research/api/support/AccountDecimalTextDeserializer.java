package com.exchange.platform.research.api.support;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import java.io.IOException;

/** 账务输入拒绝JSON浮点/数字到字符串的隐式强制转换。 */
public class AccountDecimalTextDeserializer extends JsonDeserializer<String> {
    /** 仅接受原始JSON字符串；金额范围和小数位数由Service校验。 */
    @Override
    public String deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        if (!parser.hasToken(JsonToken.VALUE_STRING)) {
            return (String) context.handleUnexpectedToken(String.class, parser);
        }
        return parser.getText();
    }
}
