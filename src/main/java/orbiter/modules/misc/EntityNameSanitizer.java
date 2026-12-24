package orbiter.modules.misc;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayDeque;
import java.util.List;

public final class EntityNameSanitizer {

    private static final int MAX_ANALYZED_NODES = 64;

    private EntityNameSanitizer() {}

    public static boolean shouldSimplify(Component component, int maxChars, int maxNodes, int maxDepth,
                                         int maxStyleScore, int maxObfuscatedChars, int maxComplexNodes) {
        NameCost cost = analyze(component, Math.max(1, maxDepth));
        return cost.truncated
            || cost.tooDeep
            || cost.nodeCount > Math.max(1, maxNodes)
            || cost.totalChars > Math.max(1, maxChars)
            || cost.styleScore > Math.max(1, maxStyleScore)
            || cost.obfuscatedChars > Math.max(1, maxObfuscatedChars)
            || cost.complexNodeCount > Math.max(1, maxComplexNodes);
    }

    public static Component simplify(Entity entity) {
        Identifier entityId = EntityType.getKey(entity.getType());
        String label = entityId == null ? "entity" : entityId.getPath().replace('_', ' ');
        return Component.literal(label + " [name hidden]");
    }

    private static NameCost analyze(Component root, int maxDepth) {
        NameCost cost = new NameCost();
        ArrayDeque<VisitNode> stack = new ArrayDeque<>();
        stack.push(new VisitNode(root, 0));
        while (!stack.isEmpty()) {
            VisitNode node = stack.removeLast();
            if (node.depth > maxDepth) {
                cost.tooDeep = true;
                return cost;
            }
            cost.nodeCount++;
            if (cost.nodeCount > MAX_ANALYZED_NODES) {
                cost.truncated = true;
                return cost;
            }
            Component component = node.component;
            int directChars = estimateDirectChars(component);
            cost.totalChars += directChars;
            cost.styleScore += estimateStyleScore(component.getStyle(), directChars);
            if (component.getStyle().isObfuscated()) {
                cost.obfuscatedChars += Math.max(directChars, 8);
            }
            if (!(component.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents)) {
                cost.complexNodeCount++;
            }
            List<Component> siblings = component.getSiblings();
            for (int index = siblings.size() - 1; index >= 0; index--) {
                if (cost.nodeCount + stack.size() >= MAX_ANALYZED_NODES) {
                    cost.truncated = true;
                    return cost;
                }
                stack.addLast(new VisitNode(siblings.get(index), node.depth + 1));
            }
        }
        return cost;
    }

    private static int estimateDirectChars(Component component) {
        if (component.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents plain) return plain.text().length();
        return 8;
    }

    private static int estimateStyleScore(Style style, int directChars) {
        if (style.isEmpty()) return 0;
        int score = 1;
        if (style.getColor() != null) score++;
        if (style.isBold()) score++;
        if (style.isItalic()) score++;
        if (style.isUnderlined()) score++;
        if (style.isStrikethrough()) score++;
        if (style.isObfuscated()) score += 4 + Math.min(4, Math.max(1, directChars / 16));
        if (style.getClickEvent() != null) score += 2;
        if (style.getHoverEvent() != null) score += 2;
        if (style.getInsertion() != null) score++;
        if (!style.getFont().toString().equals("minecraft:default")) score++;
        return score;
    }

    private static final class NameCost {
        int totalChars, nodeCount, styleScore, obfuscatedChars, complexNodeCount;
        boolean tooDeep, truncated;
    }

    private record VisitNode(Component component, int depth) {}
}
