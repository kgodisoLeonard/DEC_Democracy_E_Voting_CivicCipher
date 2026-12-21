package org.civiccipher;
import java.util.*;
final class Json {
    static Object parse(String s){var p=new Parser(s);Object x=p.value(0);p.ws();if(p.i!=s.length())throw new IllegalArgumentException("Unexpected JSON suffix");return x;}
    static Map<String,Object> object(String s){Object x=parse(s);if(!(x instanceof Map<?,?>))throw new IllegalArgumentException("Expected JSON object");return cast(x);}
    @SuppressWarnings("unchecked") static Map<String,Object> cast(Object x){return (Map<String,Object>)x;}
    static String stringify(Object x){StringBuilder b=new StringBuilder();write(x,b);return b.toString();}
    static void write(Object x,StringBuilder b){
        if(x==null){b.append("null");return;}
        if(x instanceof String s){b.append('"');for(char c:s.toCharArray()){switch(c){case '"'->b.append("\\\"");case '\\'->b.append("\\\\");case '\n'->b.append("\\n");case '\r'->b.append("\\r");case '\t'->b.append("\\t");default->{if(c<32)b.append(String.format("\\u%04x",(int)c));else b.append(c);}}}b.append('"');return;}
        if(x instanceof Number || x instanceof Boolean){b.append(x);return;}
        if(x instanceof Map<?,?> m){b.append('{');boolean first=true;for(var e:m.entrySet()){if(!first)b.append(',');first=false;write(e.getKey().toString(),b);b.append(':');write(e.getValue(),b);}b.append('}');return;}
        if(x instanceof Iterable<?> a){b.append('[');boolean first=true;for(Object v:a){if(!first)b.append(',');first=false;write(v,b);}b.append(']');return;}write(x.toString(),b);
    }
    private static final class Parser{
        final String s;int i;Parser(String s){this.s=s;} void ws(){while(i<s.length()&&Character.isWhitespace(s.charAt(i)))i++;}
        boolean take(char c){ws();if(i<s.length()&&s.charAt(i)==c){i++;return true;}return false;}
        void need(char c){if(!take(c))throw new IllegalArgumentException("Expected "+c);}
        Object value(int d){if(d>50)throw new IllegalArgumentException("JSON nesting too deep");ws();if(i>=s.length())throw new IllegalArgumentException("Incomplete JSON");char c=s.charAt(i);
            if(c=='{'){i++;Map<String,Object> m=new LinkedHashMap<>();if(take('}'))return m;do{ws();String k=string();need(':');if(m.containsKey(k))throw new IllegalArgumentException("Duplicate key");m.put(k,value(d+1));}while(take(','));need('}');return m;}
            if(c=='['){i++;List<Object>a=new ArrayList<>();if(take(']'))return a;do{a.add(value(d+1));}while(take(','));need(']');return a;}
            if(c=='"')return string();
            for(String k:List.of("true","false","null"))if(s.startsWith(k,i)){i+=k.length();return k.equals("null")?null:Boolean.valueOf(k);}
            int a=i;while(i<s.length()&&"-+0123456789.eE".indexOf(s.charAt(i))>=0)i++;if(a==i)throw new IllegalArgumentException("Invalid JSON value");String v=s.substring(a,i);try{if(!v.matches("-?(0|[1-9][0-9]*)([.][0-9]+)?([eE][+-]?[0-9]+)?"))throw new NumberFormatException();if(v.contains(".")||v.contains("e")||v.contains("E")){double n=Double.parseDouble(v);if(!Double.isFinite(n))throw new NumberFormatException();return n;}return Long.valueOf(v);}catch(NumberFormatException e){throw new IllegalArgumentException("Invalid number");}}
        String string(){need('"');StringBuilder b=new StringBuilder();while(i<s.length()){char c=s.charAt(i++);if(c=='"')return b.toString();if(c<32)throw new IllegalArgumentException("Invalid character");if(c!='\\'){b.append(c);continue;}if(i>=s.length())break;char e=s.charAt(i++);switch(e){case '"','\\','/'->b.append(e);case 'n'->b.append('\n');case 'r'->b.append('\r');case 't'->b.append('\t');case 'b'->b.append('\b');case 'f'->b.append('\f');case 'u'->{if(i+4>s.length())throw new IllegalArgumentException("Invalid escape");b.append((char)Integer.parseInt(s.substring(i,i+4),16));i+=4;}default->throw new IllegalArgumentException("Invalid escape");}}throw new IllegalArgumentException("Unclosed string");}
    }
}
