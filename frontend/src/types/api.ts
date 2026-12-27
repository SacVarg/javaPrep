export type Difficulty = 'EASY' | 'MEDIUM' | 'HARD' | 'EXPERT';
export type ProgressStatus = 'NOT_STARTED' | 'LEARNING' | 'NEEDS_REVISION' | 'MASTERED';
export type EntityType = 'QUESTION' | 'CODING_PROBLEM' | 'SYSTEM_DESIGN' | 'SCENARIO' | 'RESOURCE' | 'SQL_EXERCISE';
export type QuestionType = 'CONCEPTUAL' | 'SCENARIO' | 'CODING' | 'ARCHITECTURE' | 'TROUBLESHOOTING';
export type ExperienceLevel = 'JUNIOR' | 'MID' | 'SENIOR' | 'LEAD' | 'ARCHITECT';

export interface User {
  id: number;
  email?: string | null;
  username?: string | null;
  active?: boolean;
  displayName: string;
  role: 'USER' | 'ADMIN';
  targetRole?: string | null;
  experienceYears?: number | null;
  dailyGoalMinutes: number;
  targetInterviewDate?: string | null;
  createdAt?: string;
}

export interface AuthResponse {
  token: string;
  tokenType: string;
  expiresAt: string;
  user: User;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface ProgressDto {
  entityType: EntityType;
  entityId: number;
  status: ProgressStatus;
  confidence?: number | null;
  attemptsCount: number;
  correctCount: number;
  lastReviewedAt?: string | null;
  nextReviewAt?: string | null;
  intervalDays: number;
  easeFactor: number;
  repetitions: number;
}

export interface SubjectSummary {
  id: number;
  slug: string;
  title: string;
  description: string;
  category: string;
  icon: string;
  color: string;
  topicCount: number;
  questionCount: number;
  attemptedCount: number;
  masteredCount: number;
  frequentlyAskedCount?: number;
  difficultyCounts?: Record<string, number>;
}

export interface SubtopicDto {
  id: number;
  slug: string;
  title: string;
  description?: string;
  questionCount?: number;
  attemptedCount?: number;
  masteredCount?: number;
}

export interface TopicDto {
  id: number;
  slug: string;
  title: string;
  description?: string;
  level?: string;
  questionCount: number;
  attemptedCount: number;
  masteredCount: number;
  frequentlyAskedCount?: number;
  difficultyCounts?: Record<string, number>;
  subtopics: SubtopicDto[];
}

export interface SubjectDetail {
  subject: SubjectSummary;
  topics: TopicDto[];
}

export interface QuestionSummary {
  id: number;
  slug: string;
  title: string;
  subjectSlug: string;
  subjectTitle: string;
  topicId?: number;
  topicTitle?: string;
  subtopicTitle?: string;
  difficulty: Difficulty;
  experienceLevel: ExperienceLevel;
  questionType: QuestionType;
  tags: string[];
  javaVersion?: string;
  springVersion?: string;
  status: ProgressStatus;
  bookmarked: boolean;
  hasNote: boolean;
  frequentlyAsked?: boolean;
}

export interface QuestionDetail {
  id: number;
  slug: string;
  title: string;
  subjectId: number;
  subjectSlug: string;
  subjectTitle: string;
  topicId?: number;
  topicSlug?: string;
  topicTitle?: string;
  subtopicId?: number;
  subtopicTitle?: string;
  difficulty: Difficulty;
  experienceLevel: ExperienceLevel;
  questionType: QuestionType;
  javaVersion?: string;
  springVersion?: string;
  tags: string[];
  answers: { quick: string; detailed: string; realWorld: string };
  practicalExample?: string;
  codeExample?: string;
  commonMistakes?: string;
  interviewerExpectations?: string;
  followUps: { prompt: string; answer: string }[];
  related: { id: number; slug: string; title: string; difficulty: Difficulty }[];
  references: { title: string; url: string }[];
  progress: ProgressDto;
  bookmarked: boolean;
  note?: string;
  frequentlyAsked?: boolean;
}

export interface CodingProblemSummary {
  id: number;
  slug: string;
  title: string;
  topic: string;
  difficulty: Difficulty;
  tags: string[];
  status: ProgressStatus;
  bookmarked: boolean;
}

export interface CodingProblemDetail {
  id: number;
  slug: string;
  title: string;
  topic: string;
  difficulty: Difficulty;
  description: string;
  constraints?: string;
  inputFormat?: string;
  outputFormat?: string;
  exampleInput?: string;
  exampleOutput?: string;
  starterCode?: string;
  hints: string[];
  expectedApproach?: string;
  timeComplexity?: string;
  spaceComplexity?: string;
  edgeCases: string[];
  explanation?: string;
  testCases: { input: string; expectedOutput: string; explanation?: string }[];
  tags: string[];
  progress: ProgressDto;
  bookmarked: boolean;
  note?: string;
  javaSolution?: string | null;
  optimizedSolution?: string | null;
}

export interface CodingAttemptResult {
  attemptId: number;
  progress: ProgressDto;
}

export interface CodingTestCaseRun {
  index: number;
  input: string;
  expectedOutput: string;
  actualOutput: string;
  stderr: string;
  compilerOutput?: string | null;
  exitCode?: number | null;
  durationMs: number;
  timedOut: boolean;
  passed: boolean;
  skipped: boolean;
  message: string;
}

export interface CodingRunResult {
  status: string;
  language: string;
  executed: boolean;
  compilerOutput?: string | null;
  durationMs: number;
  passedCount: number;
  totalCount: number;
  allPassed: boolean;
  timedOut: boolean;
  cases: CodingTestCaseRun[];
  message: string;
}

export interface SqlExerciseSummary {
  id: number;
  slug: string;
  title: string;
  difficulty: Difficulty;
  topic: string;
  status: ProgressStatus;
  bookmarked: boolean;
}

export interface SqlExerciseDetail {
  id: number;
  slug: string;
  title: string;
  difficulty: Difficulty;
  topic: string;
  description: string;
  schemaSql: string;
  sampleDataSql: string;
  expectedResult: string;
  hint?: string;
  solutionSql: string;
  explanation?: string;
  progress: ProgressDto;
  bookmarked: boolean;
  note?: string;
}

export interface SystemDesignSummary {
  id: number;
  slug: string;
  title: string;
  category: 'HLD' | 'LLD';
  difficulty: Difficulty;
  summary: string;
  patterns: string[];
  status: ProgressStatus;
  bookmarked: boolean;
}

export interface SystemDesignDetail extends Omit<SystemDesignSummary, 'patterns'> {
  requirements: string[];
  nonFunctionalRequirements: string[];
  capacityEstimation: string;
  architectureDiagram: string;
  apiDesign: string;
  databaseDesign: string;
  components: string;
  dataFlow: string;
  scalingStrategy: string;
  failureHandling: string;
  security: string;
  bottlenecks: string;
  tradeOffs: string;
  patterns: string[];
  javaImplementation: string;
  progress: ProgressDto;
  note?: string;
}

export interface ScenarioSummary {
  id: number;
  slug: string;
  title: string;
  category: string;
  difficulty: Difficulty;
  summary: string;
  tags: string[];
  status: ProgressStatus;
  bookmarked: boolean;
}

export interface ScenarioDetail extends Omit<ScenarioSummary, 'category'> {
  category: string;
  problemDescription: string;
  symptoms: string[];
  questionsToAsk: string[];
  investigationApproach: string;
  tools: string[];
  rootCauses: string[];
  troubleshootingSteps: string[];
  resolution: string;
  prevention: string;
  interviewAnswer: string;
  progress: ProgressDto;
  note?: string;
}

export interface ResourceView {
  id: number;
  url: string;
  title: string;
  publisher?: string;
  author?: string;
  publicationDate?: string;
  retrievedAt?: string;
  subjectId?: number | null;
  topicLabel?: string;
  summary?: string;
  sourceType: string;
  verified: boolean;
  attribution?: string;
}

export interface Dashboard {
  hasActivity: boolean;
  readinessScore: number;
  readinessBreakdown: {
    questionMastery: number;
    codingCoverage: number;
    mockPerformance: number;
    revisionHealth: number;
  };
  totalQuestions: number;
  attemptedQuestions: number;
  masteredQuestions: number;
  needsRevisionQuestions: number;
  learningQuestions: number;
  codingTotal: number;
  codingAttempted: number;
  codingSolved: number;
  codingSuccessRate?: number | null;
  topicsTotal: number;
  topicsMastered: number;
  designTotal: number;
  designCompleted: number;
  weakestTopics: TopicInsight[];
  strongestTopics: TopicInsight[];
  mockInterviewCount: number;
  mockInterviewAverageScore?: number | null;
  currentStreakDays: number;
  dailyGoalMinutes: number;
  minutesPracticedToday: number;
  dueRevisionCount: number;
  overdueRevisionCount: number;
  upcomingRevisions: UpcomingRevision[];
  recommendedTopics: TopicInsight[];
  recentActivity: ActivityItem[];
}

export interface TopicInsight {
  subjectId: number;
  subjectSlug: string;
  subjectTitle: string;
  topicId: number;
  topicTitle: string;
  totalQuestions: number;
  attempted: number;
  mastered: number;
  needsRevision: number;
  accuracy?: number | null;
  masteryPercent: number;
  reason: string;
}

export interface UpcomingRevision {
  questionId: number;
  slug: string;
  title: string;
  dueAt: string;
  status: ProgressStatus;
  overdue: boolean;
}

export interface ActivityItem {
  type: string;
  title: string;
  detail?: string;
  timestamp: string;
  route?: string;
}

export interface Analytics {
  days: number;
  hasActivity: boolean;
  activity: { date: string; attempts: number; correct: number; minutes: number }[];
  subjects: { subjectId: number; slug: string; title: string; totalQuestions: number; attempted: number; mastered: number; needsRevision: number; masteryPercent: number; accuracy?: number | null }[];
  difficultyBreakdown: { difficulty: string; total: number; attempted: number; mastered: number }[];
  coding: { total: number; attempted: number; solved: number; successRate?: number | null; byDifficulty: { difficulty: string; total: number; attempted: number; mastered: number }[] };
  mock: { completedCount: number; averageScore?: number | null; trend: { date: string; score: number; mode: string }[] };
  revision: { tracked: number; dueNow: number; overdue: number; mastered: number; needsRevision: number; learning: number; reviewedLast30Days: number; retentionRate?: number | null };
  streaks: { current: number; longest: number; activeDays: number; lastActiveDate?: string | null };
}

export interface MockModeOption {
  value: string;
  label: string;
}

export interface MockInterviewSummary {
  id: number;
  mode: string;
  evaluator: 'RULE_BASED' | 'AI';
  title: string;
  status: string;
  questionCount: number;
  answeredCount: number;
  totalScore?: number | null;
  createdAt: string;
  completedAt?: string | null;
}

export interface MockQuestion {
  mockQuestionId: number;
  sequence: number;
  questionId: number;
  title: string;
  topic?: string;
  subject?: string;
  difficulty?: string;
  experienceLevel?: string;
  questionType?: string;
  javaVersion?: string;
  springVersion?: string;
}

export interface MockAnswer {
  sequence: number;
  mockQuestionId: number;
  questionId: number;
  questionTitle: string;
  answerText: string;
  scores: { technicalAccuracy: number; depth: number; practicalExperience: number; problemSolving: number; communication: number };
  overallScore: number;
  feedback: string;
  missingConcepts: string[];
  modelAnswer?: string;
  evaluator: string;
  answeredAt: string;
}

export interface MockInterviewDetail {
  id: number;
  mode: string;
  evaluator: 'RULE_BASED' | 'AI';
  title: string;
  status: string;
  questionCount: number;
  currentIndex: number;
  answeredCount: number;
  currentQuestion?: MockQuestion | null;
  answers: MockAnswer[];
  totalScore?: number | null;
  createdAt: string;
  completedAt?: string | null;
}

export interface RoadmapSummary {
  id: number;
  name: string;
  goalType: string;
  durationDays: number;
  startDate: string;
  targetDate: string;
  dailyMinutes: number;
  status: string;
  totalTasks: number;
  completedTasks: number;
  progressPercent: number;
  currentDayNumber: number;
  createdAt: string;
}

export interface RoadmapTask {
  id: number;
  dayNumber: number;
  scheduledDate: string;
  title: string;
  description?: string;
  taskType: string;
  subjectId?: number;
  subjectTitle?: string;
  topicId?: number;
  topicTitle?: string;
  questionId?: number;
  questionTitle?: string;
  questionSlug?: string;
  codingProblemId?: number;
  codingProblemTitle?: string;
  codingProblemSlug?: string;
  systemDesignId?: number;
  systemDesignTitle?: string;
  systemDesignSlug?: string;
  scenarioId?: number;
  scenarioTitle?: string;
  scenarioSlug?: string;
  estimatedMinutes: number;
  status: string;
  sortOrder: number;
}

export interface RoadmapDetail {
  summary: RoadmapSummary;
  tasks: RoadmapTask[];
}

export interface RevisionDueItem {
  questionId: number;
  slug: string;
  title: string;
  subjectSlug: string;
  subjectTitle: string;
  difficulty?: Difficulty;
  status: ProgressStatus;
  nextReviewAt?: string;
  overdue: boolean;
  overdueDays?: number;
}

export interface RevisionStats {
  dueNow: number;
  overdue: number;
  dueToday: number;
  tracked: number;
  mastered: number;
  needsRevision: number;
  learning: number;
  reviewedLast7Days: number;
}

export interface BookmarkItem {
  id: number;
  entityType: EntityType;
  entityId: number;
  title: string;
  subtitle?: string;
  slug?: string;
  difficulty?: string;
  externalUrl?: string;
  createdAt: string;
}

export interface NoteItem {
  id: number;
  entityType: EntityType;
  entityId: number;
  title: string;
  subtitle?: string;
  slug?: string;
  externalUrl?: string;
  content: string;
  updatedAt: string;
}

export interface AiStatus {
  enabled: boolean;
  keyConfigured: boolean;
  available: boolean;
  provider: string;
  model?: string;
  dailyLimitPerUser: number;
  requestsToday: number;
  remainingToday: number;
  message: string;
}

export interface AdminAiConfig {
  providerName: string;
  baseUrl: string;
  model: string;
  apiKeyEnvVar: string;
  enabled: boolean;
  maxOutputTokens: number;
  temperature: number;
  dailyRequestLimit: number;
  keyConfigured: boolean;
  available: boolean;
  message: string;
}

export interface SearchResults {
  content: {
    type: string;
    id: number;
    slug: string;
    title: string;
    snippet: string;
    subject?: string;
    difficulty?: string;
    route: string;
  }[];
  totalElements: number;
  totalPages: number;
  page: number;
  size: number;
}


export interface AdminUserView {
  id: number;
  username?: string | null;
  email?: string | null;
  displayName: string;
  role: 'USER' | 'ADMIN';
  active: boolean;
  createdAt?: string;
  updatedAt?: string;
}

export interface AdminQuestionSummary {
  id: number;
  slug: string;
  title: string;
  subjectId: number;
  subjectTitle?: string;
  topicId?: number;
  topicTitle?: string;
  subtopicId?: number;
  subtopicTitle?: string;
  difficulty: string;
  experienceLevel: string;
  questionType: string;
  tags: string[];
  publicationStatus: 'DRAFT' | 'PUBLISHED';
  frequentlyAsked: boolean;
  sourceResourceId?: number | null;
  ingestionJobId?: number | null;
  createdAt: string;
  updatedAt: string;
  similarityWarning?: string | null;
  archivedAt?: string | null;
  archivedByRunId?: number | null;
  archiveReason?: string | null;
}

export interface AdminQuestionDetail extends AdminQuestionSummary {
  subjectSlug?: string;
  topicSlug?: string;
  javaVersion?: string;
  springVersion?: string;
  answers: { quick: string; detailed: string; realWorld: string };
  practicalExample?: string;
  codeExample?: string;
  commonMistakes?: string;
  interviewerExpectations?: string;
  followUps: { prompt: string; answer: string }[];
  references: { title: string; url: string }[];
  answersConsolidatedAt?: string | null;
}

export interface IngestionJobView {
  id: number;
  url: string;
  status: string;
  errorMessage?: string | null;
  httpStatus?: number | null;
  contentType?: string | null;
  title?: string | null;
  summary?: string | null;
  resourceId?: number | null;
  requestedBy?: number | null;
  createdAt: string;
  startedAt?: string | null;
  completedAt?: string | null;
  subjectId?: number | null;
  subjectSlug?: string | null;
  subjectTitle?: string | null;
  topicLabel?: string | null;
  generationStatus: string;
  generationMessage?: string | null;
  questionCount: number;
  resourceTitle?: string | null;
  resourceUrl?: string | null;
  resourcePublicationStatus?: string | null;
  hasExtractedContent: boolean;
  updatedAt?: string | null;
  approvedAt?: string | null;
}

export interface AdminResourceView {
  id: number;
  url: string;
  title: string;
  publisher?: string | null;
  author?: string | null;
  publicationDate?: string | null;
  retrievedAt?: string | null;
  subjectId?: number | null;
  subjectTitle?: string | null;
  topicLabel?: string | null;
  summary?: string | null;
  sourceType: string;
  verified: boolean;
  attribution?: string | null;
  publicationStatus: 'DRAFT' | 'PUBLISHED';
  extractedContent?: string | null;
  ingestionJobId?: number | null;
  createdBy?: number | null;
  createdAt?: string | null;
}

export interface IngestionJobDetail {
  job: IngestionJobView;
  resource?: AdminResourceView | null;
  questions: AdminQuestionSummary[];
}

export interface IngestResult {
  jobId: number;
  status: string;
  duplicate: boolean;
  resource?: ResourceView | null;
  message: string;
  generationStatus: string;
  generationMessage?: string | null;
  questionCount: number;
  subjectSlug?: string | null;
  topicLabel?: string | null;
}

export interface ResourceSummary {
  id: number;
  url: string;
  title: string;
  publisher?: string;
  author?: string;
  publicationDate?: string;
  retrievedAt?: string;
  subjectId?: number;
  topicLabel?: string;
  summary?: string;
  sourceType: string;
  verified: boolean;
  attribution?: string;
  publicationStatus: string;
}

export interface PublishResult {
  message: string;
  job?: IngestionJobView | null;
  resource: AdminResourceView;
  publishedQuestions: number;
}


// ---------------------------------------------------------------------------
// Deterministic Admin Question Bank Cleanup
// ---------------------------------------------------------------------------

export interface CleanupQuestionRef {
  id: number;
  slug: string;
  title: string;
  subjectId: number;
  subjectSlug?: string | null;
  subjectTitle?: string | null;
  topicId: number;
  topicSlug?: string | null;
  topicTitle?: string | null;
  subtopicId?: number | null;
  publicationStatus: 'DRAFT' | 'PUBLISHED';
  frequentlyAsked: boolean;
  completenessScore: number;
  archived: boolean;
  archivedAt?: string | null;
  createdAt?: string | null;
}

export interface CleanupDuplicateGroup {
  key: string;
  type: 'EXACT' | 'SIMILAR';
  retained: CleanupQuestionRef;
  duplicates: CleanupQuestionRef[];
  maxScore: number;
  reasons: string[];
}

export interface CleanupCategoryChange {
  questionId: number;
  title: string;
  currentSubjectId?: number | null;
  currentSubjectSlug?: string | null;
  currentSubjectTitle?: string | null;
  currentTopicId?: number | null;
  currentTopicSlug?: string | null;
  currentTopicTitle?: string | null;
  currentSubtopicId?: number | null;
  recommendedSubjectId: number;
  recommendedSubjectSlug?: string | null;
  recommendedSubjectTitle?: string | null;
  recommendedTopicId?: number | null;
  recommendedTopicSlug?: string | null;
  recommendedTopicTitle?: string | null;
  confidence: number;
  reason: string;
  evidence: string[];
}

export interface CleanupNeedsReviewItem {
  questionId: number;
  title: string;
  currentSubjectId?: number | null;
  currentSubjectTitle?: string | null;
  currentTopicId?: number | null;
  currentTopicTitle?: string | null;
  suggestedSubjectId?: number | null;
  suggestedSubjectTitle?: string | null;
  suggestedTopicId?: number | null;
  suggestedTopicTitle?: string | null;
  confidence: number;
  reason: string;
  evidence: string[];
}

export interface CleanupPreview {
  generatedAt: string;
  totalAnalyzed: number;
  duplicateGroupsCount: number;
  duplicatesToArchive: number;
  exactDuplicateGroupsCount: number;
  exactDuplicatesToArchive: number;
  similarDuplicateGroupsCount: number;
  similarDuplicatesToArchive: number;
  incorrectCategoriesCount: number;
  recommendedCategoryChangesCount: number;
  needsReviewCount: number;
  exactDuplicateGroups: CleanupDuplicateGroup[];
  similarDuplicateGroups: CleanupDuplicateGroup[];
  incorrectCategories: CleanupCategoryChange[];
  recommendedCategoryChanges: CleanupCategoryChange[];
  needsReviewItems: CleanupNeedsReviewItem[];
  fingerprint: string;
  alreadyClean: boolean;
}

export interface CleanupAppliedArchive {
  questionId: number;
  slug: string;
  title: string;
  retainedQuestionId: number;
  retainedTitle: string;
  groupType: string;
  score: number;
  reasons: string[];
}

export type CleanupRunStatus = 'APPLYING' | 'APPLIED' | 'FAILED' | 'REVERSED';

export interface CleanupRunView {
  id: number;
  createdBy?: number | null;
  createdAt: string;
  fingerprint: string;
  status: CleanupRunStatus;
  archivedCount: number;
  categoryChangeCount: number;
  exactDuplicateCount: number;
  similarDuplicateCount: number;
  needsReviewCount: number;
  reversedAt?: string | null;
  reversedBy?: number | null;
  archivedQuestions: CleanupAppliedArchive[];
  categoryChanges: CleanupCategoryChange[];
}

export type CleanupJobStatus =
  | 'QUEUED'
  | 'ANALYZING'
  | 'ANALYSIS_COMPLETED'
  | 'READY_TO_APPLY'
  | 'APPLYING'
  | 'COMPLETED'
  | 'FAILED'
  | 'INTERRUPTED'
  | 'SUPERSEDED';

export interface CleanupJobView {
  id: number;
  createdBy?: number | null;
  createdAt: string;
  updatedAt: string;
  startedAt?: string | null;
  analysisCompletedAt?: string | null;
  completedAt?: string | null;
  status: CleanupJobStatus;
  phase: string;
  fingerprint?: string | null;
  totalQuestions: number;
  processedQuestions: number;
  progressPercent: number;
  duplicateGroupsCount: number;
  duplicatesToArchive: number;
  categoryCorrectionsCount: number;
  needsReviewCount: number;
  errorCount: number;
  lastError?: string | null;
  preview?: CleanupPreview | null;
  applyTotal: number;
  applyProcessed: number;
  archivedAppliedCount: number;
  categoryChangesAppliedCount: number;
  runId?: number | null;
  run?: CleanupRunView | null;
  resultMessage?: string | null;
}

export interface StartCleanupJobRequest {
  refresh?: boolean;
}

export interface CleanupApplyResult {
  runId?: number | null;
  appliedAt: string;
  archivedCount: number;
  categoryChangeCount: number;
  needsReviewCount: number;
  message: string;
  run?: CleanupRunView | null;
  refreshedPreview?: CleanupPreview | null;
}

export interface CleanupArchivedQuestion {
  question: CleanupQuestionRef;
  archivedByRunId?: number | null;
  archiveReason?: string | null;
  archivedAt?: string | null;
  archivedBy?: number | null;
}

export interface CleanupRestoreResult {
  questionId: number;
  slug: string;
  title: string;
  restored: boolean;
  message: string;
}

export interface CleanupReverseResult {
  runId: number;
  alreadyReversed: boolean;
  restoredQuestions: number;
  revertedCategoryChanges: number;
  skipped: number;
  message: string;
  run: CleanupRunView;
}

export interface CleanupAuditEntry {
  id: number;
  userId?: number | null;
  action: string;
  entityType?: string | null;
  entityId?: number | null;
  details?: string | null;
  ipAddress?: string | null;
  createdAt: string;
}

// ---------------------------------------------------------------------------
// Admin Answer Consolidation (preview / apply / rollback)
// ---------------------------------------------------------------------------

export interface AnswerSections {
  quick: string;
  detailed: string;
  realWorld: string;
}

export interface AnswerConsolidationItem {
  questionId: number;
  slug: string;
  title: string;
  subjectSlug?: string | null;
  subjectTitle?: string | null;
  publicationStatus: 'DRAFT' | 'PUBLISHED';
  before: AnswerSections;
  after: AnswerSections;
  removedBlocks: number;
  reasons: string[];
  charsBefore: number;
  charsAfter: number;
}

export interface AnswerConsolidationPreview {
  generatedAt: string;
  totalQuestionsScanned: number;
  questionsChanged: number;
  duplicateBlocksRemoved: number;
  charsBefore: number;
  charsAfter: number;
  items: AnswerConsolidationItem[];
  fingerprint: string;
  alreadyConsolidated: boolean;
}

export interface AnswerConsolidationRunItem {
  questionId: number;
  slug: string;
  title: string;
  original: AnswerSections;
  consolidated: AnswerSections;
  removedBlocks: number;
  reasons: string[];
  rolledBackAt?: string | null;
}

export interface AnswerConsolidationRunView {
  id: number;
  createdBy?: number | null;
  createdAt: string;
  updatedAt: string;
  fingerprint: string;
  status: 'APPLIED' | 'ROLLED_BACK';
  questionsChanged: number;
  sectionsBefore: number;
  sectionsAfter: number;
  charsBefore: number;
  charsAfter: number;
  rolledBackAt?: string | null;
  rolledBackBy?: number | null;
  items: AnswerConsolidationRunItem[];
}

export interface AnswerConsolidationApplyResult {
  runId: number;
  appliedAt: string;
  questionsChanged: number;
  message: string;
  run: AnswerConsolidationRunView;
  refreshedPreview: AnswerConsolidationPreview;
}

export interface AnswerConsolidationRollbackResult {
  runId: number;
  alreadyRolledBack: boolean;
  restoredQuestions: number;
  skipped: number;
  message: string;
  run: AnswerConsolidationRunView;
}

// ---------------------------------------------------------------------------
// Similarity preflight for creating/editing and importing questions
// ---------------------------------------------------------------------------

export interface SimilarQuestionMatch {
  id: number;
  slug: string;
  title: string;
  subjectId: number;
  subjectTitle?: string | null;
  topicId?: number | null;
  topicTitle?: string | null;
  publicationStatus: string;
  exact: boolean;
  similar: boolean;
  score: number;
  titleSimilarity: number;
  contentSimilarity: number;
  tfidfCosine: number;
  sharedTokens: number;
  reasons: string[];
}

export interface ClassificationSuggestion {
  subjectId?: number | null;
  subjectSlug?: string | null;
  subjectTitle?: string | null;
  topicId?: number | null;
  topicSlug?: string | null;
  topicTitle?: string | null;
  status: 'CONFIDENT' | 'NEEDS_REVIEW';
  confidence: number;
  score: number;
  reason: string;
  evidence: string[];
}

export interface QuestionSimilarityCheck {
  hasWarnings: boolean;
  exactMatch: boolean;
  message: string;
  matches: SimilarQuestionMatch[];
  suggestedCategory?: ClassificationSuggestion | null;
}

// ---------------------------------------------------------------------------
// Coding Playground (isolated runner; never executed in the Spring Boot app)
// ---------------------------------------------------------------------------

export interface PlaygroundExerciseSummary {
  id: number;
  slug: string;
  title: string;
  language: string;
  difficulty: Difficulty;
  topic: string;
  summary: string;
  sampleCount: number;
}

export interface PlaygroundSample {
  id: number;
  input: string;
  expectedOutput: string;
  explanation?: string | null;
}

export interface PlaygroundExerciseDetail {
  id: number;
  slug: string;
  title: string;
  language: string;
  difficulty: Difficulty;
  topic: string;
  description: string;
  starterCode: string;
  solutionCode: string;
  hints: string[];
  samples: PlaygroundSample[];
}

export interface PlaygroundRunResult {
  status: string;
  language: string;
  stdout: string;
  stderr: string;
  compilerOutput: string;
  exitCode?: number | null;
  durationMs: number;
  timedOut: boolean;
  executed: boolean;
  expectedOutput?: string | null;
  outputMatches?: boolean | null;
  comparisonMessage?: string | null;
  message: string;
}
