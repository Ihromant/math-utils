package ua.ihromant.mathutils.group;

import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public class GapInteractor implements AutoCloseable {
    private static final String SENTINEL = "__GAP_END__";

    private final Process process;
    private final BufferedWriter writer;
    private final BufferedReader reader;
    private final ObjectMapper om = new ObjectMapper();

    public GapInteractor() throws IOException {
        this.process = new ProcessBuilder("./gap", "-q", "-x", "100000")
                .directory(new File("/home/ihromant/maths/gap-4.14.0"))
                .redirectErrorStream(true)
                .start();
        this.writer = process.outputWriter();
        this.reader = process.inputReader();

        // Load LOOPS once at startup and wait until GAP is ready
        eval("LoadPackage(\"LOOPS\");");
    }

    private synchronized String eval(String command) throws IOException {
        writer.write(command);
        writer.write("\nPrint(\"\\n" + SENTINEL + "\\n\");\n");
        writer.flush();

        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.equals(SENTINEL)) {
                break;
            }
            sb.append(line);
        }
        return sb.toString().trim();
    }

    public Group smallGroup(int order, int index) throws IOException {
        String joined = eval("CayleyTable(IntoLoop(SmallGroup(" + order + "," + index + ")));");
        int[][] arr = om.readValue(joined, int[][].class);
        int[][] table = new int[order][order];
        for (int i = 0; i < order; i++) {
            for (int j = 0; j < order; j++) {
                table[i][j] = arr[i][j] - 1;
            }
        }
        return new TableGroup("SG(" + order + "," + index + ")", table);
    }

    public String identifyGroup(Group g) throws IOException {
        String repr = Arrays.deepToString(g.asTable().table());
        return eval("StructureDescription(IntoGroup(LoopByCayleyTable(" + repr + ")));");
    }

    public int groupId(Group g) throws IOException {
        String repr = Arrays.deepToString(g.asTable().table());
        String joined = eval("IdGroup(IntoGroup(LoopByCayleyTable(" + repr + ")));");
        return om.readValue(joined, int[].class)[1];
    }

    public int groupCount(int order) throws IOException {
        return Integer.parseInt(eval("NumberSmallGroups(" + order + ");"));
    }

    public List<List<List<Integer>>> gapCycles(int order, int index) throws IOException {
        String line = eval(
                "Print(PrintString(GeneratorsOfGroup(Image(IsomorphismPermGroup(SmallGroup("
                        + order + "," + index + "))))));"
        ).replace(" ", "").replace("\\", "");
        return parseCycles(line);
    }

    public String identifyByCycles(List<List<List<Integer>>> cycles) throws IOException {
        String repr = cycles.stream()
                .map(base -> base.stream()
                        .map(l -> l.stream().map(Object::toString)
                                .collect(Collectors.joining(",", "(", ")")))
                        .collect(Collectors.joining()))
                .collect(Collectors.joining(",", "[", "]"));
        return eval("StructureDescription(Group(" + repr + "));");
    }

    @Override
    public synchronized void close() throws IOException {
        if (process.isAlive()) {
            try {
                writer.write("quit;\n");
                writer.flush();
            } catch (IOException ignored) {
                // Process may already be closing
            } finally {
                process.destroy();
            }
        }
    }

    public static List<List<List<Integer>>> parseCycles(String line) {
        List<List<List<Integer>>> cycles = new ArrayList<>();
        cycles.add(new ArrayList<>());
        cycles.getLast().add(new ArrayList<>());
        int from = findNext(line, 0);
        int to = findNext(line, from);
        char c;
        while ((c = line.charAt(to)) != ']') {
            cycles.getLast().getLast().add(Integer.parseInt(line.substring(from + 1, to)));
            from = to;
            to = findNext(line, from);
            if (c == ')') {
                char next = line.charAt(to);
                if (next == ',') {
                    cycles.add(new ArrayList<>());
                    cycles.getLast().add(new ArrayList<>());
                    from = to;
                    to = findNext(line, from);
                    from = to;
                    to = findNext(line, from);
                }
                if (next == '(') {
                    cycles.getLast().add(new ArrayList<>());
                    from = to;
                    to = findNext(line, from);
                }
            }
        }
        return cycles;
    }

    private static int findNext(String s, int from) {
        for (int i = from + 1; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return i;
            }
        }
        return s.length();
    }
}
