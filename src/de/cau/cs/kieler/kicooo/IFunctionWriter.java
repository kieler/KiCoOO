package de.cau.cs.kieler.kicooo;

public interface IFunctionWriter extends AutoCloseable {

    public void addLines(Iterable<String> statements);

    public void addLine(String statement);

    public void formatLine(String format, Object... args);
    
}
