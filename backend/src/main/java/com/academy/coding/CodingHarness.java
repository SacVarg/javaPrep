package com.academy.coding;

import java.util.Map;

/**
 * Per-problem Java harnesses appended to the learner's skeleton before it is sent to
 * the isolated sandbox runner. The harness reads the seeded test-case input format and
 * prints the result of the learner's method so the backend can compare it with the
 * expected output. This class only builds source text; it never compiles or runs code.
 */
public final class CodingHarness {

    public record Spec(String fileName, String mainClass, String harnessSource) {
    }

    private static final Map<String, Spec> SPECS = Map.ofEntries(
            Map.entry("two-sum", spec("Solution.java", """
                    int[] nums = readInts(readLine(r));
                    int target = Integer.parseInt(readLine(r).trim());
                    System.out.println(joinInts(new Solution().twoSum(nums, target)));
                    """)),
            Map.entry("valid-parentheses", spec("Solution.java", """
                    String s = readLine(r);
                    System.out.println(new Solution().isValid(s));
                    """)),
            Map.entry("best-time-to-buy-and-sell-stock", spec("Solution.java", """
                    int[] prices = readInts(readLine(r));
                    System.out.println(new Solution().maxProfit(prices));
                    """)),
            Map.entry("group-anagrams", spec("Solution.java", """
                    String line = readLine(r).trim();
                    String[] words = line.isEmpty() ? new String[0] : line.split("\\\\s+");
                    java.util.List<java.util.List<String>> groups = new Solution().groupAnagrams(words);
                    StringBuilder sb = new StringBuilder();
                    for (java.util.List<String> group : groups) {
                        if (sb.length() > 0) sb.append('\\n');
                        for (int i = 0; i < group.size(); i++) {
                            if (i > 0) sb.append(' ');
                            sb.append(group.get(i));
                        }
                    }
                    System.out.println(sb);
                    """)),
            Map.entry("longest-substring-without-repeating-characters", spec("Solution.java", """
                    String s = readLine(r);
                    System.out.println(new Solution().lengthOfLongestSubstring(s));
                    """)),
            Map.entry("product-of-array-except-self", spec("Solution.java", """
                    int[] nums = readInts(readLine(r));
                    System.out.println(joinInts(new Solution().productExceptSelf(nums)));
                    """)),
            Map.entry("merge-intervals", spec("Solution.java", """
                    int n = Integer.parseInt(readLine(r).trim());
                    int[][] intervals = new int[n][];
                    for (int i = 0; i < n; i++) {
                        int[] pair = readInts(readLine(r));
                        intervals[i] = new int[]{pair[0], pair[1]};
                    }
                    int[][] merged = new Solution().merge(intervals);
                    StringBuilder sb = new StringBuilder();
                    for (int[] interval : merged) {
                        if (sb.length() > 0) sb.append('\\n');
                        sb.append(interval[0]).append(' ').append(interval[1]);
                    }
                    System.out.println(sb);
                    """)),
            Map.entry("binary-tree-level-order-traversal", spec("Solution.java", """
                    TreeNode root = buildTree(readLine(r));
                    java.util.List<java.util.List<Integer>> levels = new Solution().levelOrder(root);
                    StringBuilder sb = new StringBuilder();
                    for (java.util.List<Integer> level : levels) {
                        if (sb.length() > 0) sb.append('\\n');
                        for (int i = 0; i < level.size(); i++) {
                            if (i > 0) sb.append(' ');
                            sb.append(level.get(i));
                        }
                    }
                    System.out.println(sb);
                    """)),
            Map.entry("number-of-islands", spec("Solution.java", """
                    int[] dims = readInts(readLine(r));
                    int rows = dims[0];
                    int cols = dims[1];
                    char[][] grid = new char[rows][];
                    for (int i = 0; i < rows; i++) {
                        grid[i] = readLine(r).trim().toCharArray();
                    }
                    System.out.println(new Solution().numIslands(grid));
                    """)),
            Map.entry("course-schedule", spec("Solution.java", """
                    int[] head = readInts(readLine(r));
                    int numCourses = head[0];
                    int m = head[1];
                    int[][] prerequisites = new int[m][];
                    for (int i = 0; i < m; i++) {
                        int[] pair = readInts(readLine(r));
                        prerequisites[i] = new int[]{pair[0], pair[1]};
                    }
                    System.out.println(new Solution().canFinish(numCourses, prerequisites));
                    """)),
            Map.entry("coin-change", spec("Solution.java", """
                    int[] coins = readInts(readLine(r));
                    int amount = Integer.parseInt(readLine(r).trim());
                    System.out.println(new Solution().coinChange(coins, amount));
                    """)),
            Map.entry("longest-increasing-subsequence", spec("Solution.java", """
                    int[] nums = readInts(readLine(r));
                    System.out.println(new Solution().lengthOfLIS(nums));
                    """)),
            Map.entry("lru-cache", spec("LRUCache.java", """
                    int[] head = readInts(readLine(r));
                    LRUCache cache = new LRUCache(head[0]);
                    int q = head[1];
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < q; i++) {
                        String[] parts = readLine(r).trim().split("\\\\s+");
                        if (parts[0].equalsIgnoreCase("GET")) {
                            if (sb.length() > 0) sb.append('\\n');
                            sb.append(cache.get(Integer.parseInt(parts[1])));
                        } else {
                            cache.put(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
                        }
                    }
                    System.out.println(sb);
                    """)),
            Map.entry("course-schedule-ii", spec("Solution.java", """
                    int[] head = readInts(readLine(r));
                    int numCourses = head[0];
                    int m = head[1];
                    int[][] prerequisites = new int[m][];
                    for (int i = 0; i < m; i++) {
                        int[] pair = readInts(readLine(r));
                        prerequisites[i] = new int[]{pair[0], pair[1]};
                    }
                    int[] order = new Solution().findOrder(numCourses, prerequisites);
                    System.out.println(order == null || order.length == 0 ? "-1" : joinInts(order));
                    """)),
            Map.entry("top-k-frequent-elements", spec("Solution.java", """
                    int[] nums = readInts(readLine(r));
                    int k = Integer.parseInt(readLine(r).trim());
                    System.out.println(joinInts(new Solution().topKFrequent(nums, k)));
                    """)),
            Map.entry("word-break", spec("Solution.java", """
                    String s = readLine(r).trim();
                    String dictLine = readLine(r).trim();
                    java.util.List<String> wordDict = new java.util.ArrayList<>();
                    if (!dictLine.isEmpty()) {
                        for (String word : dictLine.split("\\\\s+")) wordDict.add(word);
                    }
                    System.out.println(new Solution().wordBreak(s, wordDict));
                    """)),
            Map.entry("trapped-rain-water", spec("Solution.java", """
                    int[] height = readInts(readLine(r));
                    System.out.println(new Solution().trap(height));
                    """)),
            Map.entry("lfu-cache", spec("LFUCache.java", """
                    int[] head = readInts(readLine(r));
                    LFUCache cache = new LFUCache(head[0]);
                    int q = head[1];
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < q; i++) {
                        String[] parts = readLine(r).trim().split("\\\\s+");
                        if (parts[0].equalsIgnoreCase("GET")) {
                            if (sb.length() > 0) sb.append('\\n');
                            sb.append(cache.get(Integer.parseInt(parts[1])));
                        } else {
                            cache.put(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
                        }
                    }
                    System.out.println(sb);
                    """)),
            Map.entry("serialize-and-deserialize-binary-tree", spec("Codec.java", """
                    TreeNode root = buildTree(readLine(r));
                    Codec codec = new Codec();
                    String data = codec.serialize(root);
                    TreeNode restored = codec.deserialize(data);
                    System.out.println(treeToString(restored));
                    """))
    );

    private CodingHarness() {
    }

    public static Spec forSlug(String slug) {
        return slug == null ? null : SPECS.get(slug);
    }

    private static Spec spec(String fileName, String body) {
        return new Spec(fileName, "Main", source(body));
    }

    private static String source(String body) {
        boolean treeProblem = body.contains("TreeNode") || body.contains("Codec");
        StringBuilder sb = new StringBuilder();
        sb.append("""

                class Main {
                    static java.io.BufferedReader reader() {
                        return new java.io.BufferedReader(new java.io.InputStreamReader(System.in));
                    }

                    static String readLine(java.io.BufferedReader reader) throws Exception {
                        String line = reader.readLine();
                        return line == null ? "" : line;
                    }

                    static int[] readInts(String line) {
                        String trimmed = line == null ? "" : line.trim();
                        if (trimmed.isEmpty()) return new int[0];
                        String[] parts = trimmed.split("\\\\s+");
                        int[] values = new int[parts.length];
                        for (int i = 0; i < parts.length; i++) values[i] = Integer.parseInt(parts[i]);
                        return values;
                    }

                    static String joinInts(int[] values) {
                        if (values == null) return "";
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < values.length; i++) {
                            if (i > 0) sb.append(' ');
                            sb.append(values[i]);
                        }
                        return sb.toString();
                    }

                    public static void main(String[] args) throws Exception {
                        java.io.BufferedReader r = reader();
                """);
        sb.append(body.indent(8));
        sb.append("""
                    }
                """);
        if (treeProblem) {
            sb.append("""

                    static TreeNode buildTree(String line) {
                        String trimmed = line == null ? "" : line.trim();
                        if (trimmed.isEmpty()) return null;
                        String[] tokens = trimmed.split("\\\\s+");
                        if (tokens.length == 0 || tokens[0].equals("null")) return null;
                        TreeNode root = new TreeNode(Integer.parseInt(tokens[0]));
                        java.util.Queue<TreeNode> queue = new java.util.ArrayDeque<>();
                        queue.add(root);
                        int index = 1;
                        while (!queue.isEmpty() && index < tokens.length) {
                            TreeNode node = queue.poll();
                            if (index < tokens.length) {
                                String token = tokens[index++];
                                if (!token.equals("null")) {
                                    node.left = new TreeNode(Integer.parseInt(token));
                                    queue.add(node.left);
                                }
                            }
                            if (index < tokens.length) {
                                String token = tokens[index++];
                                if (!token.equals("null")) {
                                    node.right = new TreeNode(Integer.parseInt(token));
                                    queue.add(node.right);
                                }
                            }
                        }
                        return root;
                    }

                    static String treeToString(TreeNode root) {
                        if (root == null) return "null";
                        java.util.List<String> values = new java.util.ArrayList<>();
                        java.util.Queue<TreeNode> queue = new java.util.LinkedList<>();
                        queue.add(root);
                        while (!queue.isEmpty()) {
                            TreeNode node = queue.poll();
                            if (node == null) {
                                values.add("null");
                            } else {
                                values.add(String.valueOf(node.val));
                                queue.add(node.left);
                                queue.add(node.right);
                            }
                        }
                        int end = values.size();
                        while (end > 0 && values.get(end - 1).equals("null")) end--;
                        return String.join(" ", values.subList(0, end));
                    }
                    """);
        }
        sb.append("""
                }
                """);
        return sb.toString();
    }
}
