// Importer interface — all platform-specific importers implement this.
// The architecture is plug-in based: add a new importer without rewriting the system.

export interface ImportResult {
  imported: number;
  skipped: number;
  errored: number;
  errors: ImportError[];
  duplicates: ImportDuplicate[];
}

export interface ImportError {
  row: number;
  field?: string;
  message: string;
  value?: string;
}

export interface ImportDuplicate {
  row: number;
  existingId: string;
  reason: string;
}

export interface ColumnMapping {
  sourceColumn: string;
  targetField: string;
}

export interface ImporterConfig {
  name: string;
  description: string;
  platform?: string; // null for generic
  requiredFields: string[];
  optionalFields: string[];
}

export interface Importer {
  readonly config: ImporterConfig;

  /** Parse raw CSV text and return preview rows */
  preview(csvText: string, mappings: ColumnMapping[]): Promise<Record<string, unknown>[]>;

  /** Validate rows and return errors */
  validate(rows: Record<string, unknown>[]): ImportError[];

  /** Detect potential duplicates against existing data */
  detectDuplicates(rows: Record<string, unknown>[], userId: string): Promise<ImportDuplicate[]>;

  /** Execute the import */
  execute(rows: Record<string, unknown>[], userId: string, batchId: string): Promise<ImportResult>;
}
