import { Background, Controls, MarkerType, Position, ReactFlow, type Edge, type Node } from '@xyflow/react';
import '@xyflow/react/dist/style.css';
import { useMemo } from 'react';
import type { StepDefinition } from '../api/types';
import { layoutFlow, stepTypeInfo } from '../lib/definition';

const PALETTE: Record<string, string> = {
  blue: '#1c7ed6',
  grape: '#ae3ec9',
  orange: '#f76707',
  gray: '#868e96',
  teal: '#0ca678',
};

/** Read-only diagram of the step graph. */
export function FlowPreview({ steps, highlight }: { steps: StepDefinition[]; highlight?: string | null }) {
  const { nodes, edges } = useMemo(() => {
    const layout = layoutFlow(steps);
    const flowNodes: Node[] = layout.nodes.map((n, i) => ({
      id: n.id,
      position: { x: n.x, y: n.y },
      data: { label: `${i === 0 ? '▶ ' : ''}${n.label}` },
      draggable: false,
      connectable: false,
      sourcePosition: Position.Right,
      targetPosition: Position.Left,
      style: {
        borderColor: PALETTE[stepTypeInfo(n.type).color],
        borderWidth: highlight === n.id ? 3 : 1.5,
        borderRadius: 8,
        fontSize: 12,
        width: 180,
      },
    }));
    const flowEdges: Edge[] = layout.edges.map((e) => ({
      id: e.id,
      source: e.source,
      target: e.target,
      label: e.label && e.label.length > 28 ? `${e.label.slice(0, 27)}…` : e.label,
      markerEnd: { type: MarkerType.ArrowClosed },
      type: 'smoothstep',
      style: { strokeWidth: 1.5 },
      labelStyle: { fontSize: 10 },
    }));
    return { nodes: flowNodes, edges: flowEdges };
  }, [steps, highlight]);

  return (
    <div style={{ height: 320, border: '1px solid var(--mantine-color-default-border)', borderRadius: 8 }}>
      <ReactFlow nodes={nodes} edges={edges} fitView fitViewOptions={{ maxZoom: 1, padding: 0.2 }} nodesDraggable={false} nodesConnectable={false} proOptions={{ hideAttribution: true }}>
        <Background />
        <Controls showInteractive={false} />
      </ReactFlow>
    </div>
  );
}
