package com.wurmonline.client.renderer.gui;

import java.util.*;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/** Project only the paths to already filtered options. The inventory browser
 * has its own expansion state and may contain unrelated or closed branches. */
final class CookChoiceTree {
    // Keep original row indices for selection and context menus. A matching
    // folder includes its contents, a matching item includes its path.
    static BitSet matching(int size,IntUnaryOperator depth,IntPredicate matches) {
        BitSet keep=new BitSet(size);
        int folder=-1;
        for (int i=0;i<size;i++) {
            int level=depth.applyAsInt(i);
            if (level<=folder) folder=-1;
            if (folder<0 && matches.test(i)) folder=level;
            if (folder>=0) keep.set(i);
        }
        int child=-1;
        for (int i=size-1;i>=0;i--) {
            int level=depth.applyAsInt(i);
            if (keep.get(i) || level<child) {
                keep.set(i);
                child=level;
            }
        }
        return keep;
    }

    static final class Row {
        final CookTargets.Node owner;
        final CookChoices.Option item;
        final int depth;
        final String group;
        int count;
        private final List<Row> children=new ArrayList<>();
        long[] memberIds() { return children.stream().mapToLong(row->row.item.id).toArray(); }

        Row(CookTargets.Node owner,CookChoices.Option item,int depth) {
            this(owner,item,depth,null);
        }
        private Row(CookTargets.Node owner,CookChoices.Option item,int depth,String group) {
            this.owner=owner;
            this.item=item;
            this.depth=depth;
            this.group=group;
        }
        private void append(List<Row> rows,Set<Long> folded,Set<String> expanded,String selected) {
            rows.add(this);
            if (folded.contains(owner.id)) return;
            // Keep each product at its first position in QL order, and only
            // combine direct siblings. A nested bag is a separate source.
            Map<String,List<Row>> products=new LinkedHashMap<>();
            if (expanded!=null) for (Row child:children) if (child.item!=null)
                products.computeIfAbsent(child.item.product,k->new ArrayList<>()).add(child);
            for (Row child:children) {
                if (child.item==null) {
                    child.append(rows,folded,expanded,selected);
                } else if (expanded==null) {
                    rows.add(child);
                } else {
                    List<Row> members=products.remove(child.item.product);
                    if (members==null) continue;
                    String key=owner.id+":"+child.item.product;
                    if (members.size()==1 && !key.equals(selected)) {
                        rows.add(child);
                        continue;
                    }
                    Row header=new Row(owner,child.item,child.depth,key);
                    header.count=members.size();
                    header.children.addAll(members);
                    rows.add(header);
                    if (expanded.contains(key)) for (Row member:members)
                        rows.add(new Row(owner,member.item,child.depth+1));
                }
            }
        }
    }

    static List<Row> rows(CookTargets t,List<CookChoices.Option> options,Set<Long> folded) {
        return rows(t,options,folded,null,null);
    }

    static List<Row> rows(CookTargets t,List<CookChoices.Option> options,Set<Long> folded,
                          Set<String> expanded,String selected) {
        Map<Long,Row> folders=new HashMap<>();
        List<Row> roots=new ArrayList<>(),result=new ArrayList<>();
        Deque<CookTargets.Node> path=new ArrayDeque<>();
        for (CookChoices.Option item:options) {
            for (Long id=t.parents.get(item.id);id!=null && path.size()<t.nodes.size();id=t.parents.get(id)) {
                CookTargets.Node node=t.nodes.get(id);
                if (node==null) break;
                path.push(node);
            }
            List<Row> level=roots;
            Row parent=null;
            while (!path.isEmpty()) {
                CookTargets.Node node=path.pop();
                Row folder=folders.get(node.id);
                if (folder==null) {
                    folder=new Row(node,null,parent==null?0:parent.depth+1);
                    folders.put(node.id,folder);
                    level.add(folder);
                }
                folder.count++;
                parent=folder;
                level=folder.children;
            }
            if (parent!=null) level.add(new Row(parent.owner,item,parent.depth+1));
        }
        for (Row root:roots) root.append(result,folded,expanded,selected);
        return result;
    }
}
