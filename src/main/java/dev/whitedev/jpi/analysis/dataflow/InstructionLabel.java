package dev.whitedev.jpi.analysis.dataflow;

import org.objectweb.asm.ConstantDynamic;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.util.Printer;

final class InstructionLabel {
    private InstructionLabel() {
    }

    static String format(AbstractInsnNode instruction, int ordinal, int line) {
        String operands = switch (instruction) {
            case VarInsnNode value -> "slot " + value.var;
            case IincInsnNode value -> "slot " + value.var + " by " + value.incr;
            case IntInsnNode value -> Integer.toString(value.operand);
            case TypeInsnNode value -> value.desc;
            case FieldInsnNode value -> value.owner + "." + value.name + " " + value.desc;
            case MethodInsnNode value -> value.owner + "." + value.name + value.desc;
            case InvokeDynamicInsnNode value -> value.name + value.desc;
            case LdcInsnNode value -> value.cst instanceof ConstantDynamic dynamic
                    ? dynamic.getName() + " " + dynamic.getDescriptor() : String.valueOf(value.cst);
            default -> "";
        };
        if (operands.length() > 200) operands = operands.substring(0, 197) + "...";
        return ordinal + "  " + Printer.OPCODES[instruction.getOpcode()]
                + (operands.isEmpty() ? "" : " " + operands.replace('\n', ' ').replace('\r', ' '))
                + (line < 0 ? "" : "  (line " + line + ")");
    }
}
