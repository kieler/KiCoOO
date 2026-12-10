package de.cau.cs.kieler.kicooo.strategies;

import java.io.PrintStream;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;

import de.cau.cs.kieler.kicooo.IFunctionWriter;
import de.cau.cs.kieler.kicooo.KOptional;
import de.cau.cs.kieler.kicooo.Utils;
import de.cau.cs.kieler.kicooo.KOptional.None;
import de.cau.cs.kieler.kicooo.KOptional.Some;
import de.cau.cs.kieler.kicooo.model.Region;
import de.cau.cs.kieler.kicooo.model.State;
import de.cau.cs.kieler.kicooo.model.Transition;
import de.cau.cs.kieler.kicooo.utilities.java.ExpressionTransformation;

public class ConnectorFunctionStrategy implements ITransitionStrategy {

    private static final String CONNECTOR_FUNCTION_PREFIX = "connector_";
    private final Function<String, IFunctionWriter> functionWriterFactory; 

    public ConnectorFunctionStrategy(Function<String, IFunctionWriter> functionWriterFactory) {
        this.functionWriterFactory = functionWriterFactory;
    }

    @Override
    public void prepareRegion(PrintStream output, Region region, int indentationLevel) {
        var connectors = region.states().stream().filter(State::isConnector).toList();
        if (!connectors.isEmpty()) {
            var stateMap = region.states().stream().collect(java.util.stream.Collectors.toMap(State::getClassName, Function.identity()));
            for (State connector : connectors) {
                String connectorFunctionName = CONNECTOR_FUNCTION_PREFIX + connector.id();
                try (var function = functionWriterFactory.apply(connectorFunctionName)) {
                    var connectorTransitions = connector.transitions();
                    generateConnectorTransitionStatements(function, connectorTransitions, stateMap);
                } catch (Exception e) {
                    throw new RuntimeException("Error while generating connector function: " + connectorFunctionName, e);
                }
            }
        }
    }

    private static void generateConnectorTransitionStatements(IFunctionWriter function, List<Transition> transitions,
            Map<String, State> stateMap) {
        for (Transition transition : transitions) {
            String targetName = Utils.formatClassName(transition.targetID());
            State targetState = retrieveTargetState(stateMap, transition, targetName);
            boolean targetIsConnector = targetState.isConnector();

            KOptional<String> guard = transition.guard().map(ExpressionTransformation::cleanUpExpression);
            KOptional<String> effect = transition.action().map(ExpressionTransformation::cleanUpExpression);

            if (guard instanceof Some(var guardExpr)) {
                function.formatLine("if (%s) {", guardExpr);
                processConnectorTransitionEffect(function, effect, 1);
                if (targetIsConnector) {
                    
                    callNextConnectorFunction(function, targetState, 1);
                } else {
                    endConnectorTransition(function, 1, targetName);
                }
                function.formatLine("}");
            } else {
                processConnectorTransitionEffect(function, effect, 0);
                if (targetIsConnector) {
                    callNextConnectorFunction(function, targetState, 0);
                } else {
                    endConnectorTransition(function, 0, targetName);
                }
            }
        }
    }

    @Override
    public void generateTransitionStatements(IFunctionWriter function, List<Transition> transitions,
            Map<String, State> stateMap) {
        boolean hasDefaultTransition = false;
        for (Transition transition : transitions) {
            String targetName = Utils.formatClassName(transition.targetID());
            State targetState = retrieveTargetState(stateMap, transition, targetName);
            boolean targetIsConnector = targetState.isConnector();

            KOptional<String> guard = transition.guard().map(ExpressionTransformation::cleanUpExpression);
            KOptional<String> effect = transition.action().map(ExpressionTransformation::cleanUpExpression);

            boolean isImmediate = transition.isImmediate();
            boolean isTermination = transition.preemption().isTermination();

            if (isTermination) {
                guard = addCondition("activeState.isTerminated()", guard);
            }

            if (!isImmediate) {
                guard = addCondition("activeState.delayedEnabled", guard);
            }

            if (guard instanceof Some(var guardExpr)) {
                function.formatLine("    if (%s) {", guardExpr);
                if (targetIsConnector) {
                    function.addLine("        activeState.leave();");

                    processConnectorTransitionEffect(function, effect, 2);
                    callNextConnectorFunction(function, targetState, 2);
                } else {
                    function.formatLine("       %s;", buildTransitionCommand(targetName, effect));
                    function.formatLine("       return true;");
                }
                function.formatLine("    }");
            } else {
                hasDefaultTransition = true;
                if (targetIsConnector) {
                    function.addLine("    activeState.leave();");

                    processConnectorTransitionEffect(function, effect, 1);
                    callNextConnectorFunction(function, targetState, 1);
                } else {
                    function.formatLine("    %s;", buildTransitionCommand(targetName, effect));
                    function.formatLine("    return true;");
                }
            }
        }
    }


    private static void callNextConnectorFunction(IFunctionWriter function, State targetState, int indentLevel) {
        String nextConnectorFunctionName = CONNECTOR_FUNCTION_PREFIX + targetState.id();
        function.formatLine("%sreturn %s();", Utils.indent(indentLevel), nextConnectorFunctionName);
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
    
    private static KOptional<String> addCondition(String condition, KOptional<String> guard) {
        return switch (guard) {
            case None<String> _none -> KOptional.of(condition);
            case Some(var value) -> KOptional.of(condition + " && (" + value + ")");
        };
    }
}
