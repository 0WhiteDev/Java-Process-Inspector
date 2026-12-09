# Bytecode Data Flow

1. In a live session, open **Loaded classes**, choose the exact class definition, and open **Method patch**. Select the method by its JVM descriptor and click **Data Flow**. The Data Flow button does not apply a patch.
2. Offline, open a saved case and use **Saved classes**, select a class with saved bytecode and a method, then click **Data Flow**.
3. Pick an argument slot or an instruction on the left. Instructions show their executable ordinal (not their byte offset), opcode, and, when available, source line.
4. Pick **Value origins / direct inputs** or **Direct value consumers** for adjacent definitions or uses. **Backward data slice** and **Forward data slice** follow dependencies transitively. **Controlling branches (normal flow)**, **Possible exception transfers**, and **Possible prior memory writes** show different kinds of evidence. Double-click or press Enter on a related site to follow it.
5. At a call instruction, choose **Receiver** or an individual **Argument** to narrow the direct origins or backward slice. For uses of the returned value, keep the call instruction selected and choose **Forward data slice**. Open **Observations and limits** to see recorded calls for the exact root definition and places where the static analysis stopped.

For example, select the timeout argument at a call that accepts a timeout, then choose **Backward data slice**. The result can include the multiplication used to convert seconds to milliseconds, the call that parsed the value, and earlier loads or stores. A control dependency is listed separately; it is not an operand origin.

## What the results mean

The analyzer builds a def-use graph from the operand stack and local slots. The view assigns each site a value ID and inserts SSA-style phi nodes when multiple definitions reach an operand. This is a use-site representation, not a fully renamed SSA IR. DUP and SWAP can conservatively join dependencies across their outputs.

Direct calls can be expanded across arguments, parameters and returns. Live mode expands calls within the selected class definition. Offline mode can also consider a uniquely identified saved class in the same recorded loader. Virtual dispatch, unresolved calls, constructors, recursion, and missing bytecode stay visible as boundaries. Offline loader matching is a candidate, not proof of resolution.

Potential memory links connect reachable earlier field or array writes within each analyzed method. Distinct known allocation sites or distinct constant array indexes rule out some aliases. Otherwise aliases remain possible. The analysis does not prove which write supplied a read, does not remove overwritten stores, and does not model heap effects across calls, threads, or native code. Normal control dependencies use postdominators. Possible exception transfers are inferred from the handler table and potential throw sites without proving the exception type or the selected handler.

Use **Data Flow** on an entry point in **Investigation Assistant**, or **Data Flow for selected reference** on a method reference with an exact definition ID in **Trace Value**. Observations match exact definition IDs, method names and descriptors. A recorded call does not confirm individual static links.

In an offline case, **Save analysis in case** pins a bounded static report. Save the case and explicitly share it in **AI / MCP** before reading it with the existing case evidence tool using the **dataflow** section. MCP neither reads additional bytecode nor starts this analysis on a live target.

Limits include 4 MiB per class, 1,200 instruction-list entries (including labels and line markers), a 160,000-slot frame budget, and a bounded exception table. Root analysis and expansion each have a cooperative two-second deadline. Expansion is capped at eight calls, depth three, and 4,000 total sites. Up to 32 reaching definitions are kept per join. Truncation and unresolved boundaries are marked partial.
