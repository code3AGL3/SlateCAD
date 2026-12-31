/// Cleaned AutoCAD TEXT / MTEXT content plus any resolved height override from `\H...;`.
#[derive(Debug, Clone, PartialEq)]
pub struct ParsedMText {
    pub text: String,
    pub height_override: Option<f64>,
}

/// Parse and strip AutoCAD MTEXT formatting directives and TEXT `%%` symbol codes.
///
/// Handles:
/// - Line breaks: `\P` and `\p...;` -> `\n` (suppressing leading blank line from `\pxqc;` etc.)
/// - Escaped literals: `\{`, `\}`, `\\`, `\~` (non-breaking space -> `' '`)
/// - Height overrides: `\H<num>;` (absolute world units) and `\H<factor>x;` (relative multiplier)
/// - Stacked fractions: `\Snum/den;`, `\Snum^den;`, `\Snum#den;` -> `num/den`
/// - Inline directives stripped: `\f...;`, `\F...;`, `\W...;`, `\Q...;`, `\T...;`, `\C...;`, `\c...;`, `\A...;`
/// - Toggles stripped: `\L`, `\l`, `\O`, `\o`, `\K`, `\k`
/// - Grouping braces `{` and `}` stripped
/// - Standard codes: `%%c`/`%%C` -> `Ø`, `%%d`/`%%D` -> `°`, `%%p`/`%%P` -> `±`, `%%u`/`%%U`/`%%o`/`%%O` stripped
pub fn parse_mtext(raw: &str, base_height: f64) -> ParsedMText {
    let mut out = String::with_capacity(raw.len());
    let mut height_override: Option<f64> = None;
    let chars: Vec<char> = raw.chars().collect();
    let len = chars.len();
    let mut i = 0;

    while i < len {
        let ch = chars[i];
        match ch {
            '\r' => {
                if i + 1 < len && chars[i + 1] == '\n' {
                    i += 1;
                }
                push_newline(&mut out);
                i += 1;
            }
            '\n' => {
                push_newline(&mut out);
                i += 1;
            }
            '{' | '}' => {
                // Grouping braces only; escaped braces are handled in '\\'.
                i += 1;
            }
            '%' if i + 2 < len && chars[i + 1] == '%' => {
                match chars[i + 2] {
                    'c' | 'C' => {
                        out.push('Ø');
                        i += 3;
                    }
                    'd' | 'D' => {
                        out.push('°');
                        i += 3;
                    }
                    'p' | 'P' => {
                        out.push('±');
                        i += 3;
                    }
                    'u' | 'U' | 'o' | 'O' => {
                        i += 3;
                    }
                    '%' => {
                        out.push('%');
                        i += 3;
                    }
                    _ => {
                        out.push('%');
                        i += 1;
                    }
                }
            }
            '\\' if i + 1 < len => {
                let next = chars[i + 1];
                match next {
                    '{' => {
                        out.push('{');
                        i += 2;
                    }
                    '}' => {
                        out.push('}');
                        i += 2;
                    }
                    '\\' => {
                        out.push('\\');
                        i += 2;
                    }
                    '~' => {
                        out.push(' ');
                        i += 2;
                    }
                    'P' => {
                        push_newline(&mut out);
                        i += 2;
                    }
                    'L' | 'l' | 'O' | 'o' | 'K' | 'k' => {
                        i += 2;
                    }
                    'p' => {
                        // Paragraph formatting `\p...;` (e.g. `\pi0,l0;`, `\pxqc;`)
                        let (payload, next_i) = read_until_semicolon(&chars, i + 2);
                        let _ = payload;
                        if !out.is_empty() && !out.ends_with('\n') {
                            out.push('\n');
                        }
                        i = next_i;
                    }
                    'H' | 'h' => {
                        let (payload, next_i) = read_until_semicolon(&chars, i + 2);
                        let trimmed = payload.trim();
                        if !trimmed.is_empty() {
                            if let Some(rel) = trimmed.strip_suffix(['x', 'X']) {
                                if let Ok(factor) = rel.trim().parse::<f64>() {
                                    if factor.is_finite() && factor > 0.0 && base_height > 0.0 {
                                        height_override = Some(base_height * factor);
                                    }
                                }
                            } else if let Ok(abs_h) = trimmed.parse::<f64>() {
                                if abs_h.is_finite() && abs_h > 0.0 {
                                    height_override = Some(abs_h);
                                }
                            }
                        }
                        i = next_i;
                    }
                    'S' | 's' => {
                        let (payload, next_i) = read_until_semicolon(&chars, i + 2);
                        let cleaned = format_stacked_fraction(payload.trim());
                        out.push_str(&cleaned);
                        i = next_i;
                    }
                    'f' | 'F' | 'W' | 'w' | 'Q' | 'q' | 'T' | 't' | 'C' | 'c' | 'A' | 'a' => {
                        let (_, next_i) = read_until_semicolon(&chars, i + 2);
                        i = next_i;
                    }
                    _ => {
                        out.push(next);
                        i += 2;
                    }
                }
            }
            _ => {
                out.push(ch);
                i += 1;
            }
        }
    }

    ParsedMText {
        text: out,
        height_override,
    }
}

fn push_newline(out: &mut String) {
    out.push('\n');
}

fn read_until_semicolon(chars: &[char], start: usize) -> (String, usize) {
    let mut payload = String::new();
    let mut idx = start;
    while idx < chars.len() {
        let c = chars[idx];
        if c == ';' {
            return (payload, idx + 1);
        }
        payload.push(c);
        idx += 1;
    }
    (payload, idx)
}

fn format_stacked_fraction(payload: &str) -> String {
    if let Some((num, den)) = payload.split_once('/') {
        format!("{}/{}", num.trim(), den.trim())
    } else if let Some((num, den)) = payload.split_once('^') {
        format!("{}/{}", num.trim(), den.trim())
    } else if let Some((num, den)) = payload.split_once('#') {
        format!("{}/{}", num.trim(), den.trim())
    } else {
        payload.to_string()
    }
}

/// Format a dimension measurement cleanly (e.g. `1300.0` -> `"1300"`, `125.50` -> `"125.5"`).
pub fn format_dimension_value(value: f64) -> String {
    if !value.is_finite() {
        return String::new();
    }
    let rounded = (value * 100.0).round() / 100.0;
    if (rounded - rounded.round()).abs() < 1e-6 {
        format!("{:.0}", rounded.round())
    } else {
        let s = format!("{:.2}", rounded);
        s.trim_end_matches('0').trim_end_matches('.').to_string()
    }
}
