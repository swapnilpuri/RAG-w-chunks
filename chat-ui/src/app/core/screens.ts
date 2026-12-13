/**
 * The 28 screens of wireframes v1.0 (DR-UI-01) in the prototype's 8 sidebar groups and order, with the register's
 * first milestone (docs/design/PROPOSED_WIREFRAME_REGISTER.md). A screen with a route is implemented; every other
 * one is listed disabled with its milestone and never rendered with fixture data (ADR-0010 §1).
 */
export interface Screen {
  /** WF-0NN */
  id: string;
  name: string;
  milestone: string;
  /** Route path without the leading slash; absent while not implemented. */
  route?: string;
}

export interface ScreenGroup {
  name: string;
  screens: Screen[];
}

const s = (n: number, name: string, milestone: string, slug?: string): Screen => {
  const id = 'WF-' + String(n).padStart(3, '0');
  return slug ? { id, name, milestone, route: `${id.toLowerCase()}-${slug}` } : { id, name, milestone };
};

export const SCREEN_GROUPS: ScreenGroup[] = [
  { name: 'Home & Access', screens: [s(1, 'Login & Registration', 'M3.2', 'login'), s(2, 'Home Dashboard', 'M4.1')] },
  { name: 'Knowledge Studio', screens: [s(3, 'Knowledge Bases', 'M6.1'), s(4, 'Ingestion Studio', 'M6.1'),
    s(5, 'Document Explorer', 'M6.1'), s(6, 'Chunking Studio', 'M6.2')] },
  { name: 'Indexing & Retrieval', screens: [s(7, 'Embedding Studio', 'M7'), s(8, 'Vector Explorer', 'M7'),
    s(12, 'Retrieval Playground', 'M3.1', 'playground')] },
  { name: 'Graph Studio', screens: [s(9, 'Knowledge Graph Explorer', 'M10.1'), s(10, 'Graph Construction Studio', 'M10.1'),
    s(11, 'Ontology Management', 'M10.2')] },
  { name: 'RAG Studio', screens: [s(13, 'Pipeline Designer', 'M13'), s(14, 'RAG Chat Studio', 'M3.1', 'chat'),
    s(15, 'Retrieval & Evidence Inspector', 'M3.1', 'evidence')] },
  { name: 'Evaluation Studio', screens: [s(16, 'Synthetic Dataset Generator', 'M5'), s(17, 'Golden Dataset Studio', 'M5'),
    s(18, 'Evaluation Studio', 'M4.1'), s(19, 'Graph Evaluation Studio', 'M11'), s(20, 'Experiment Comparison', 'M4.1'),
    s(21, 'Regression Dashboard', 'M16'), s(22, 'Failure Analysis Studio', 'M4.2')] },
  { name: 'Models & Operations', screens: [s(23, 'Model & Prompt Registry', 'M3.1', 'registry'),
    s(24, 'Training & Index Management', 'M7'), s(25, 'Trace Explorer', 'M3.1', 'traces'),
    s(26, 'Observability Dashboard', 'M3.1', 'observability'), s(27, 'Feedback & Improvement', 'M17')] },
  { name: 'Administration', screens: [s(28, 'Administration', 'M3.2', 'admin')] },
];

export const SCREENS: Screen[] = SCREEN_GROUPS.flatMap(g => g.screens);

export function screen(id: string): Screen {
  const found = SCREENS.find(x => x.id === id);
  if (!found) throw new Error(`unknown screen ${id}`);
  return found;
}
