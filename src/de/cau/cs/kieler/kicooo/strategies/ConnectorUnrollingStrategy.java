package de.cau.cs.kieler.kicooo.strategies;

import java.io.PrintStream;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.cau.cs.kieler.kicooo.IFunctionWriter;
import de.cau.cs.kieler.kicooo.KOptional;
import de.cau.cs.kieler.kicooo.Utils;
import de.cau.cs.kieler.kicooo.KOptional.None;
import de.cau.cs.kieler.kicooo.KOptional.Some;
import de.cau.cs.kieler.kicooo.model.Region;
import de.cau.cs.kieler.kicooo.model.State;
import de.cau.cs.kieler.kicooo.model.Transition;
import de.cau.cs.kieler.kicooo.utilities.java.ExpressionTransformation;

public class ConnectorUnrollingStrategy implements ITransitionStrategy {

    public void prepareRegion(PrintStream output, Region region, int indentationLevel) {
        // No special preparation needed for connector unrolling strategy
    }

    @Override
    public void generateTransitionStatements(IFunctionWriter function, List<Transition> transitions,
            Map<String, State> stateMap) {
        boolean hasDefaultTransition = false;

        for (Transition transition : transitions) {
            KOptional<String> guard = transition.guard().map(ExpressionTransformation::cleanUpExpression);
            KOptional<String> effect = transition.action().map(ExpressionTransformation::cleanUpExpression);
            String targetName = Utils.formatClassName(transition.targetID());
            State targetState = retrieveTargetState(stateMap, transition, targetName);
            boolean targetIsConnector = targetState.isConnector();
            // System.out.println("Processing transition " + transition + " to " + targetState + " isConnector: "
            //         + targetIsConnector);

            boolean isImmediate = transition.isImmediate();
            boolean isTermination = transition.preemption().isTermination();

            if (isTermination) {
                guard = addCondition("activeState.isTerminated()", guard);
            }

            if (!isImmediate) {
                guard = addCondition("activeState.delayedEnabled", guard);
            }

            switch (guard) {
                case Some(var guardExpr):
                    function.formatLine("    if (%s) {", guardExpr);
                    if (targetIsConnector) {
                        // explicitly leave the current state; don't use the transitionTo helper method
                        // We are relatively certain that the active state is not null here, because we
                        // are in a transition.
                        function.addLine("        activeState.leave();");
                        processConnectorTransitionEffect(function, effect, 2);

                        unrollConnector(function, stateMap, 2, targetState, Set.of());
                    } else {
                        function.formatLine("        %s;", buildTransitionCommand(targetName, effect));
                        function.formatLine("        return true;");
                    }
                    function.addLine("    }");
                    break;
                case None<String> _none:
                    hasDefaultTransition = true;
                    if (targetIsConnector) {
                        // explicitly leave the current state; don't use the transitionTo helper method
                        // We are relatively certain that the active state is not null here, because we
                        // are in a transition.
                        function.addLine("    activeState.leave();");

                        processConnectorTransitionEffect(function, effect, 1);

                        unrollConnector(function, stateMap, 1, targetState, Set.of());
                    } else {
                        function.formatLine("    %s;", buildTransitionCommand(targetName, effect));
                        function.formatLine("    return true;");
                    }
            }
        }
    }

    private static KOptional<String> addCondition(String condition, KOptional<String> guard) {
        return switch (guard) {
            case None<String> _none -> KOptional.of(condition);
            case Some(var value) -> KOptional.of(condition + " && (" + value + ")");
        };
    }

    private static void generateConnectorTransitionStatements(IFunctionWriter method, List<Transition> transitions,
            Map<String, State> stateMap,
            int indentLevel, Set<String> visitedConnectors) {
        boolean hasDefaultTransition = false;
        for (Transition transition : transitions) {
            KOptional<String> guard = transition.guard().map(ExpressionTransformation::cleanUpExpression);
            KOptional<String> effect = transition.action().map(ExpressionTransformation::cleanUpExpression);
            String targetName = Utils.formatClassName(transition.targetID());
            State targetState = retrieveTargetState(stateMap, transition, targetName);
            if (visitedConnectors.contains(targetName)) {
                throw new IllegalStateException("Cycle detected in connector transitions involving: " + targetName);
            }
            boolean targetIsConnector = targetState.isConnector();
            System.out.println("Processing connector transition " + transition + " to " + targetState + " isConnector: "
                    + targetIsConnector);
            Set<String> nextVisitedConnectors = new HashSet<>(visitedConnectors) {
                {
                    add(targetName);
                }
            };

            switch (guard) {
                case Some(var guardExpr):
                    method.formatLine("%sif (%s) {", Utils.indent(indentLevel), guardExpr);

                    if (targetIsConnector) {
                        // Continue unrolling the connector transitions
                        processConnectorTransitionEffect(method, effect, indentLevel + 1);
                        unrollConnector(method, stateMap, indentLevel + 1, targetState, nextVisitedConnectors);
                    } else {
                        // Execute the transition to the target state by doing the second half of the
                        // transitionTo method manually
                        processConnectorTransitionEffect(method, effect, indentLevel + 1);

                        endConnectorTransition(method, indentLevel + 1, targetName);
                    }
                    method.formatLine("%s}", Utils.indent(indentLevel));
                    break;
                case None<String> _none:
                    hasDefaultTransition = true;
                    if (targetIsConnector) {
                        // Continue unrolling the connector transitions
                        processConnectorTransitionEffect(method, effect, indentLevel);

                        unrollConnector(method, stateMap, indentLevel, targetState, nextVisitedConnectors);
                    } else {
                        processConnectorTransitionEffect(method, effect, indentLevel);

                        endConnectorTransition(method, indentLevel, targetName);
                    }
                    break;
            }
        }

        if (!hasDefaultTransition) {
            throw new IllegalStateException("No default transition found in connector transitions: " + transitions);
        }
    }

    private static void unrollConnector(IFunctionWriter method, Map<String, State> stateMap, int indentLevel,
            State targetState, Set<String> nextVisitedConnectors) {
        var connectorTransitions = targetState.transitions();
        generateConnectorTransitionStatements(method, connectorTransitions, stateMap, indentLevel,
                nextVisitedConnectors);
    }

    private static State retrieveTargetState(Map<String, State> stateMap, Transition transition, String targetName) {
        State targetState = stateMap.get(targetName);
        if (targetState == null) {
            throw new IllegalStateException("Target state not found for transition: " + transition);
        }
        return targetState;
    }

    private static void endConnectorTransition(IFunctionWriter method, int indentLevel, String targetName) {
        method.formatLine("%sactiveState = %s;", Utils.indent(indentLevel), targetName);

        method.formatLine("%sactiveState.reset();", Utils.indent(indentLevel));
        method.formatLine("%sactiveState.enter();", Utils.indent(indentLevel));
        method.formatLine("%sactiveState.delayedEnabled = false;", Utils.indent(indentLevel));
        method.formatLine("%sreturn true;", Utils.indent(indentLevel));
    }

    private static void processConnectorTransitionEffect(IFunctionWriter method, KOptional<String> effect,
            int indentLevel) {
        if (effect instanceof Some(var effect_string)) {
            method.formatLine("%s// Execute transition effect", Utils.indent(indentLevel));
            method.formatLine("%s%s;", Utils.indent(indentLevel), effect_string);
        }
    }

    private static String buildTransitionCommand(String target, KOptional<String> effect) {
        return switch (effect) {
            case None<String> _none -> String.format("transitionTo(%s)", target);
            case Some(var effect_string) ->
                String.format("transitionTo(%s, () -> { %s; })", target, effect_string);
        };
    }

}