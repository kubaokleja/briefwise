package com.briefwise.shared.infrastructure.csv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class Rfc4180Test {

    @Test
    void fields_with_commas_quotes_and_line_breaks_round_trip() {
        List<String> fields = List.of("plain", "a, b", "say \"hi\"", "two\nlines", "");

        String line = Rfc4180.line(fields);

        assertThat(line).isEqualTo("plain,\"a, b\",\"say \"\"hi\"\"\",\"two\nlines\",\n");
        assertThat(Rfc4180.parse(line)).containsExactly(fields);
    }

    @Test
    void crlf_ends_a_record_and_an_open_quote_is_an_error() {
        assertThat(Rfc4180.parse("a,b\r\nc,d\r\n")).containsExactly(List.of("a", "b"), List.of("c", "d"));
        assertThatThrownBy(() -> Rfc4180.parse("a,\"b\n")).isInstanceOf(IllegalStateException.class);
    }
}
