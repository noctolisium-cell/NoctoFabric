package com.noctolisium.noctofabric.api.skill;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Описание классовой ветки прокачки (DAG) с проверкой целостности графа и защитой от циклов.
 */
public final class SkillTreeDefinition {
    private final String classId;
    private final String displayName;
    private final Map<String, SkillNode> nodes;
    private final Map<String, Double> baseStats;

    public SkillTreeDefinition(
            String classId,
            String displayName,
            List<SkillNode> nodeList,
            Map<String, Double> baseStats
    ) {
        this.classId = classId;
        this.displayName = displayName;
        Map<String, SkillNode> map = new LinkedHashMap<>();
        for (SkillNode node : nodeList) {
            if (map.put(node.nodeId(), node) != null) {
                throw new IllegalArgumentException("Дубликат nodeId '" + node.nodeId() + "' в ветке класса '" + classId + "'");
            }
        }
        this.nodes = Collections.unmodifiableMap(map);
        this.baseStats = Collections.unmodifiableMap(new HashMap<>(baseStats));
    }

    public String classId() {
        return classId;
    }

    public String displayName() {
        return displayName;
    }

    public Map<String, SkillNode> nodes() {
        return nodes;
    }

    public SkillNode getNode(String nodeId) {
        return nodes.get(nodeId);
    }

    public Map<String, Double> baseStats() {
        return baseStats;
    }

    /**
     * Проверяет граф ветки на ошибки: несуществующие ссылки, неверные ранги/цены, самоблокировки и циклы (DFS).
     * Возвращает список ошибок (пустой список = граф валиден).
     */
    public List<String> validate() {
        List<String> errors = new ArrayList<>();

        for (SkillNode node : nodes.values()) {
            if (node.maxRank() < 1) {
                errors.add("Узел '" + node.nodeId() + "' имеет maxRank < 1");
            }
            if (node.pointCostPerRank() < 1) {
                errors.add("Узел '" + node.nodeId() + "' имеет pointCostPerRank < 1");
            }
            if (!classId.equals(node.classId())) {
                errors.add("Узел '" + node.nodeId() + "' принадлежит классу '" + node.classId() + "', ожидался '" + classId + "'");
            }
            for (String prereq : node.prerequisiteNodeIds()) {
                if (prereq.equals(node.nodeId())) {
                    errors.add("Узел '" + node.nodeId() + "' ссылается сам на себя в prerequisiteNodeIds");
                } else if (!nodes.containsKey(prereq)) {
                    errors.add("Узел '" + node.nodeId() + "' требует несуществующий узел '" + prereq + "'");
                }
            }
            for (String excl : node.mutuallyExclusiveNodeIds()) {
                if (excl.equals(node.nodeId())) {
                    errors.add("Узел '" + node.nodeId() + "' взаимоисключает сам себя");
                } else if (!nodes.containsKey(excl)) {
                    errors.add("Узел '" + node.nodeId() + "' ссылается на несуществующий взаимоисключающий узел '" + excl + "'");
                }
            }
        }

        // Проверка на циклы в графе зависимостей (0 = не посещён, 1 = в стеке, 2 = проверен)
        Map<String, Integer> color = new HashMap<>();
        for (String nodeId : nodes.keySet()) {
            if (color.getOrDefault(nodeId, 0) == 0) {
                if (hasCycle(nodeId, color)) {
                    errors.add("Обнаружен цикл зависимостей в ветке класса '" + classId + "' (узел '" + nodeId + "')");
                    break;
                }
            }
        }

        return errors;
    }

    private boolean hasCycle(String nodeId, Map<String, Integer> color) {
        color.put(nodeId, 1);
        SkillNode node = nodes.get(nodeId);
        if (node != null) {
            for (String prereq : node.prerequisiteNodeIds()) {
                if (!nodes.containsKey(prereq)) {
                    continue;
                }
                int state = color.getOrDefault(prereq, 0);
                if (state == 1) {
                    return true;
                }
                if (state == 0 && hasCycle(prereq, color)) {
                    return true;
                }
            }
        }
        color.put(nodeId, 2);
        return false;
    }
}
