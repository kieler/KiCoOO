package de.cau.cs.kieler.kicooo.strategies;

import java.io.PrintStream;
import java.util.List;
import java.util.Map;

import de.cau.cs.kieler.kicooo.IFunctionWriter;
import de.cau.cs.kieler.kicooo.model.State;
import de.cau.cs.kieler.kicooo.model.Transition;
import de.cau.cs.kieler.kicooo.model.Region;

public interface ITransitionStrategy {

    public void prepareRegion(PrintStream output, Region region, int indentationLevel);

    public void generateTransitionStatements(IFunctionWriter function, List<Transition> transitions,
            Map<String, State> stateMap);
}
