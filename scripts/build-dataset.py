#!/usr/bin/env python3
"""Builds the reviewed starter evaluation dataset and its corpus.

Design notes
------------
- Every corpus document and every query/label pair in REVIEWED_CASES was written
  and checked by hand against the document text. The generator only assembles
  files and assigns ids; it does not invent relevance.
- GENERATED_CASES are derived mechanically from document titles by the function
  at the bottom. They are labeled GENERATED_UNREVIEWED and the dataset's review
  block records exactly how many cases are in each category. Aggregation code
  reports them separately.
- Run:  python scripts/build-dataset.py  (from the repository root)
"""
import hashlib
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
DOCS_OUT = ROOT / "datasets" / "corpus" / "docs.jsonl"
DATASET_OUT = ROOT / "datasets" / "starter-dataset.json"

# ---------------------------------------------------------------------------
# Corpus. Each entry: (topic, title, text). Ids are assigned per topic below.
# Content is deliberately specific: each document states concrete facts so that
# evidence phrases in the dataset can be verified against actual document text.
# ---------------------------------------------------------------------------
CORPUS = []


def add(topic, title, text):
    CORPUS.append((topic, title, text.strip()))


# ---- caching ---------------------------------------------------------------
add("cach", "CDN edge caching basics", "A content delivery network stores copies of responses at edge locations close to users. When a request arrives at the edge, the CDN serves the cached copy if present and unexpired, otherwise it forwards to origin. Cache-Control and s-maxage headers decide how long an edge may keep a response.")
add("cach", "Cache stampede and how to prevent it", "A cache stampede happens when a popular cache entry expires and many workers simultaneously fetch the same data from the database. Prevention options include request coalescing where one request recomputes while others wait, probabilistic early expiration that refreshes entries before they expire, and per-key locks so only one worker rebuilds an entry.")
add("cach", "Choosing TTL values for cached data", "A time to live value trades freshness against load. Frequently changing data such as stock levels needs a short TTL of a few seconds, while marketing pages tolerate minutes or hours. A good practice is to start with the longest TTL users find acceptable and shorten only when staleness complaints arrive.")
add("cach", "Redis maxmemory policies and eviction", "Redis evicts keys when maxmemory is reached according to the configured policy. allkeys-lru evicts the least recently used key across all keys, volatile-lru only evicts keys with an expiry set, and noeviction returns errors on writes. Picking the wrong policy silently deletes session data or blocks writes.")
add("cach", "HTTP cache headers explained", "HTTP caching is controlled by response headers. Cache-Control sets directives such as max-age, no-store, and must-revalidate. ETag provides a validator for conditional requests, and Last-Modified gives a timestamp validator. Vary lists request headers that make responses differ, most importantly the authorization and accept-encoding headers.")
add("cach", "Cache invalidation strategies", "Invalidation is the hardest problem in caching. Options include deleting keys after a write, versioning cache keys so new writes use new key namespaces, and short TTLs that bound staleness. Event driven invalidation listens to a change stream and deletes affected keys, which keeps caches fresh at the cost of coupling.")
add("cach", "Write-through versus write-behind caching", "In write-through caching every write goes to the cache and the backing store synchronously, so the cache is always consistent but writes are slower. Write-behind writes acknowledge immediately and flush to the store later, which improves latency but risks data loss if the cache crashes before flushing.")
add("cach", "Cache warming for cold starts", "A cold cache makes the first requests of a deployment slow because every lookup misses. Cache warming preloads known popular entries at startup or before traffic ramps. Warming should be driven by real access patterns, for example yesterday's most requested pages, rather than guessing a static list.")
add("cach", "How LRU eviction works", "Least recently used eviction tracks access order and discards the entry not touched for the longest time. True LRU needs a linked list plus a hash map, which is why many systems approximate it with sampling, like Redis does. LRU fails when a single scan touches many entries once and pushes out hot data, which LFU handles better.")
add("cach", "Negative caching of not found responses", "Negative caching stores responses such as 404 Not Found or DNS NXDOMAIN so repeated requests for missing resources do not hit the backend. Without it, a missing object that clients keep requesting turns every miss into an origin request. A short TTL such as thirty seconds is usually enough.")
add("cach", "Preventing dogpile effects on batch jobs", "The dogpile effect is the same failure mode as a stampede in scheduled systems: many consumers trigger the same expensive job when a shared marker expires. Serialization through a lock table and jitter in schedules so jobs do not all start on the same minute are the standard fixes.")
add("cach", "Distributed cache coherence problems", "When a cache is spread over many nodes, invalidating one copy does not remove the others. Coherence schemes range from publish subscribe invalidation bus to write-through with a shared cache tier. Without coherence, users see inconsistent data depending on which cache node served them.")
add("cach", "Designing cache keys", "Cache keys must capture every input that changes the response. A key built only from the path breaks when the response depends on the authorization header or query parameters. Hash long parameter lists, include the API version, and document the key format because debugging cache bugs starts with reading keys.")
add("cach", "Memoization of pure function results", "Memoization caches the output of a pure function for a given input. It helps for recursive computations with overlapping subproblems such as dynamic programming. Memoization must never be applied to functions with side effects, because a cached result silently skips those effects on later calls.")
add("cach", "Cache hit ratio as an operational metric", "The cache hit ratio is the fraction of requests served without touching the backend. A ratio that drops suddenly usually means an eviction policy change, a key format change in a deploy, or an expiration spike. Track hit ratio per cache tier and per key prefix rather than only as one global number.")
add("cach", "Multi tier caching in web applications", "A typical stack caches in several layers: the browser, a CDN, a reverse proxy such as Varnish, and an application level cache like Redis. Each layer has different invalidation control, so a purge tool must know which layers it can clear. Debugging staleness means checking each layer in order from client to origin.")
add("cach", "Web cache poisoning attacks", "Web cache poisoning tricks a cache into storing a harmful response that is then served to other users. Attackers find unkeyed inputs, meaning request parts that affect the response but not the cache key, and inject malicious content through them. Defenses include keying all security relevant inputs and never caching responses reflecting user input.")
add("cach", "Stale while revalidate pattern", "The stale-while-revalidate Cache-Control directive lets a server return a cached response immediately while refreshing it in the background. Users get instant responses and the cache stays warm. It is well suited for content where a few seconds of staleness is acceptable, such as product listings or news feeds.")
add("cach", "Browser caching behavior", "Browsers cache responses according to Cache-Control directives and heuristic freshness. Responses without explicit freshness information may be heuristically cached based on Last-Modified age. A hard refresh revalidates the main document but subresources may still come from cache, which surprises developers debugging stale assets.")
add("cach", "Object caching in ORM frameworks", "Object relational mappers keep an identity map and sometimes a second level cache of query results. First level caching is per session and prevents duplicate queries inside one transaction. Second level caching across sessions risks stale aggregates after direct SQL updates, so it needs invalidation on every write path.")

# ---- message queues --------------------------------------------------------
add("mq", "Kafka partitioning fundamentals", "Kafka splits a topic into partitions, and each partition is an ordered append only log on one broker. Ordering is guaranteed only within a partition, so producers that need related messages in order must send them with the same partition key. More partitions mean more parallel consumers but also more open file handles.")
add("mq", "Consumer lag and how to reduce it", "Consumer lag is the difference between the latest offset in a partition and the offset a consumer group has committed. Growing lag means consumers cannot keep up with production rate. Fixes include adding consumers up to the partition count, increasing batch sizes, or speeding up slow processing inside the consumer loop.")
add("mq", "At least once delivery semantics", "At least once delivery guarantees that a message is processed one or more times, never zero times. It is implemented with acknowledgments after processing and redelivery on timeout. The consequence is duplicate processing during retries, so consumers must be idempotent or deduplicate by message id.")
add("mq", "Dead letter queues in practice", "A dead letter queue collects messages that repeatedly fail processing. Moving them out of the main queue prevents one poison message from blocking the stream. Every dead lettered message should carry the original error and retry count so operators can decide whether to fix data, fix code, or replay.")
add("mq", "Idempotent consumers design", "An idempotent consumer produces the same result no matter how many times the same message is delivered. Common techniques include storing processed message ids in a deduplication table, using upserts keyed by a business id, and conditional updates that fail if the version has already advanced.")
add("mq", "RabbitMQ topic and fanout exchanges", "RabbitMQ routes messages through exchanges. A fanout exchange copies each message to every bound queue, a topic exchange matches routing keys against patterns with wildcards, and a direct exchange matches exact keys. Dead letter exchanges catch rejected or expired messages from any of these.")
add("mq", "Backpressure between producers and consumers", "Backpressure is the signal that tells producers to slow down when consumers fall behind. Queues absorb bursts temporarily, but an unbounded queue only hides overload until memory runs out. Explicit flow control, bounded queues, and rejecting publishes when watermark levels are exceeded keep systems stable.")
add("mq", "Message ordering guarantees", "Ordering in messaging systems is scoped: Kafka preserves order per partition, RabbitMQ per queue with a single consumer, and cloud queues often provide none. Achieving strict global ordering requires one partition or serialization point, which caps throughput, so most designs order only what must be ordered.")
add("mq", "Exactly once semantics in Kafka", "Kafka achieves exactly once processing for a single application using idempotent producers and transactions that atomically commit offsets with output. Exactly once does not extend across arbitrary external systems; writing to a database and committing a Kafka offset cannot be one atomic action without an outbox pattern.")
add("mq", "Kafka retention and log compaction", "Kafka keeps records until the retention time or size limit is reached. Log compaction is an alternative for keyed topics: it keeps at least the latest record for each key forever, which makes the topic behave like a changelog. Compacted topics back state stores and table-like views.")
add("mq", "SQS visibility timeout explained", "In Amazon SQS a message becomes invisible when a consumer receives it and reappears after the visibility timeout if not deleted. A processing loop that takes longer than the timeout causes duplicate delivery to another consumer, so the timeout must exceed worst case processing time or be extended actively.")
add("mq", "Replaying messages from a dead letter queue", "Replay copies dead lettered messages back to the original queue after the failure cause is fixed. A safe replay moves messages in batches, preserves message attributes, and marks replayed copies to avoid loops. Replaying before understanding the failure usually sends everything back to the dead letter queue.")
add("mq", "Schema registry and message compatibility", "A schema registry stores the schemas of messages and enforces compatibility rules when producers evolve them. Backward compatibility means new schema can read old data, forward compatibility means old schema can read new data. Without enforcement, a single field rename can break every consumer at once.")
add("mq", "Batch consumption tradeoffs", "Consuming messages in batches amortizes network and commit overhead and often improves throughput by an order of magnitude. The tradeoff is latency and failure granularity: one failing record in a batch either blocks the batch or requires partial commit logic that tracks offsets per record.")
add("mq", "Handling poison messages", "A poison message crashes or permanently fails every consumer that receives it. Without handling it loops forever. Standard handling counts delivery attempts, and after a threshold moves the message to a dead letter queue. Logging the full payload of the poison message is essential for diagnosis.")
add("mq", "Priority queues and fairness", "Priority queues deliver high priority messages first, which starves low priority traffic under sustained load. Alternatives include weighted fair queuing that guarantees each class a share. Before adding priorities, check whether the real need is more capacity, because priority fixes symptoms only.")
add("mq", "Delayed and scheduled messages", "Some brokers support delivering messages after a delay, useful for retries with backoff and scheduled jobs. RabbitMQ needs a plugin or TTL plus dead letter exchange tricks, Kafka has no native delay and applications use a delay topic with timestamp based assignment.")
add("mq", "Transactional outbox pattern", "The transactional outbox solves dual writes: a service writes the domain change and an event row in one local transaction, and a relay publishes outbox rows to the broker afterward. Consumers must tolerate duplicates. The outbox trades a small publish delay for guaranteed consistency between database and events.")
add("mq", "Log compaction versus TTL retention", "Log compaction keeps the newest record per key, while time based retention deletes records by age regardless of keys. Choose compaction when consumers need the current state of every key, choose TTL retention when records are events whose history matters. Compact plus delete settings can combine both.")
add("mq", "MirrorMaker for cross cluster replication", "MirrorMaker replicates records from one Kafka cluster to another, commonly for disaster recovery or aggregating regional clusters. It preserves partitioning by key but offsets differ between clusters, so consumers need offset translation or must resume from timestamps after a failover.")

# ---- databases -------------------------------------------------------------
add("db", "B-tree index internals", "A B-tree index keeps keys sorted in pages and searches in logarithmic page reads. Writes update the tree in place and may split pages. Because every secondary index entry stores the primary key, wide primary keys inflate all secondary indexes, which is why short surrogate keys are recommended.")
add("db", "Covering indexes and index only scans", "A covering index contains every column a query needs, so the engine answers from the index without visiting the table. This index only scan is dramatically faster for hot queries. The cost is extra write amplification on every insert and update touching those columns.")
add("db", "Finding and fixing N plus one queries", "The N plus one pattern issues one query for a list and then one query per item. It is usually introduced by lazy loading in an ORM. Fix it by fetching the relation in the same query with a join or a batched IN clause. Detect it with query counting in tests or a slow query log showing many similar statements.")
add("db", "Connection pooling configuration", "A connection pool reuses database connections instead of opening one per request. Pool too small and requests queue for a connection, pool too large and the database spends its budget on context switching. Start with a few dozen connections per service and scale only when the database CPU is underused.")
add("db", "MVCC and snapshot isolation", "Multi version concurrency control keeps old row versions so readers never block writers. PostgreSQL stores old versions as dead tuples that vacuum must clean, MySQL InnoDB keeps undo logs. Snapshot isolation gives each transaction a consistent view but allows write skew, which serializable level prevents.")
add("db", "Write ahead logging explained", "Write ahead logging writes a description of every change to a log on stable storage before applying it to data pages. After a crash the database replays the log to restore consistency. Group commit batches several transactions into one log flush, trading a little latency for much better throughput.")
add("db", "How a query planner chooses plans", "The query planner estimates row counts from statistics and costs candidate plans such as index scan versus sequential scan. Bad estimates come from stale statistics, correlated columns, and type mismatches that disable indexes. Reading the actual execution plan, not just the estimated one, is the first debugging step.")
add("db", "Table partitioning strategies", "Partitioning splits a large table into pieces by range, list, or hash of a column. It helps by pruning scans to relevant partitions and by making retention cheap, since dropping a partition is instant unlike a bulk delete. The partition key must appear in most queries or pruning never happens.")
add("db", "Read replicas and replication lag", "Read replicas serve reads off a primary by streaming changes. Replication lag means a replica can be seconds behind, so a user who writes then immediately reads may not see their own data. Read after write consistency needs routing that user's reads to the primary for a short window.")
add("db", "Optimistic versus pessimistic locking", "Optimistic locking assumes conflicts are rare: reads carry a version and updates fail if the version changed. Pessimistic locking takes row locks upfront and blocks concurrent writers. Optimistic scales better for low contention; pessimistic avoids retry storms under high contention on the same rows.")
add("db", "Full text search in relational databases", "PostgreSQL tsvector and tsquery provide full text search with ranking and dictionaries, and GIN indexes make term lookups fast. It fits moderate corpora and simple ranking. Heavy relevance tuning, facets, and synonyms usually outgrow it, at which point a dedicated search engine earns its keep.")
add("db", "JSON columns and indexing them", "JSON columns hold flexible structures but escape normalization, so queries that filter or join on JSON paths need expression or GIN indexes to stay fast. Keep fields used for filtering and relationships in real columns, and reserve JSON for truly variable payloads such as webhook bodies.")
add("db", "Denormalization when and why", "Denormalization copies or precomputes data to avoid joins at read time. It is justified for hot read paths whose join cost dominates, and paid for with more complex writes and drift risk. Every denormalized field needs one clear owner write path that keeps it consistent.")
add("db", "Foreign keys are not optional", "Foreign keys prevent orphan rows and encode the schema's real relationships. Teams skip them for performance or migration flexibility and pay later with inconsistent data that no query can trust. Bulk loads can disable them temporarily and revalidate, which is cheaper than living without them.")
add("db", "Transaction isolation levels compared", "Read committed sees only committed rows per statement, repeatable read keeps a snapshot per transaction, and serializable emulates serial execution. Lower levels are faster but allow anomalies such as nonrepeatable reads and phantoms. Choose the level by which anomaly would actually corrupt your data.")
add("db", "Vacuum and dead tuples in PostgreSQL", "PostgreSQL MVCC leaves dead tuples after updates until vacuum reclaims them. Autovacuum tunes itself but falls behind on very high churn tables, causing table and index bloat. Long running transactions hold back the horizon and are the most common reason vacuum cannot free anything.")
add("db", "Using the slow query log", "The slow query log records statements whose execution exceeded a threshold. Turn it on in production at a forgiving threshold, sample rather than log everything, and aggregate by normalized statement shape. The log answers which queries deserve work, while an execution plan explains how to fix each one.")
add("db", "Sharding a relational database", "Sharding spreads rows over independent databases by a shard key such as tenant id. It adds real cost: cross shard transactions and joins become application problems, rebalancing is painful, and the shard key choice is nearly irreversible. Shard only after indexes, caching, and partitioning are exhausted.")
add("db", "Lazy loading pitfalls in ORMs", "Lazy loading defers fetching relations until accessed, which hides queries inside loops and serialization. Accessing a lazy collection during JSON serialization can trigger dozens of queries after the response building started. Prefer explicit eager fetching for known access patterns and keep transactions short.")
add("db", "Safe database migration practices", "Safe migrations are backward compatible in stages: add columns and tables first, deploy code that writes them, backfill in batches, then switch reads and finally drop old columns in a later release. A migration that cannot run while the old code serves traffic risks an unrecoverable deploy.")

# ---- networking and security ----------------------------------------------
add("net", "The TLS 1.3 handshake", "TLS 1.3 finishes the handshake in one round trip by sending key shares with the first flight. It removed legacy cipher suites and now always provides forward secrecy with ephemeral keys. Session tickets allow resumption with zero round trips at the cost of some forward secrecy unless used carefully.")
add("net", "HTTP/2 multiplexing benefits", "HTTP/2 multiplexes many streams over one connection, removing head of line blocking at the HTTP layer and reducing connection churn. Streams are prioritized so critical assets can go first. TCP level head of line blocking remains, which is why QUIC moves loss recovery into the transport for streams.")
add("net", "DNS resolution steps", "Resolving a name walks from a resolver to root servers, top level domain servers, and the authoritative server, with caching at each step controlled by TTL records. DNS delays are a real latency budget item; connection setup that resolves many names serially multiplies that cost.")
add("net", "Load balancer algorithms", "Load balancers distribute requests with round robin, least connections, least response time, or consistent hashing. Least connections handles uneven request durations better than round robin. Consistent hashing keeps a user on the same backend across topology changes, which matters for sticky caches and sessions.")
add("net", "Mutual TLS for service to service calls", "Mutual TLS has both sides present certificates, so the connection authenticates the server and the client. Inside a cluster it gives strong workload identity without passwords and encrypts internal traffic. Certificate rotation must be automatic because manually rotated workload certificates expire and cause outages.")
add("net", "JWT validation done right", "A JSON web token is validated by checking the signature against the issuer's public keys, the expiry and not before claims, and the audience and issuer values. Accepting the none algorithm or skipping audience checks has caused real breaches. Keep token lifetimes short and revoke by key rotation or denylist.")
add("net", "OAuth scopes and least privilege", "OAuth scopes let a user grant an application limited access, for example read only calendar instead of the whole account. Clients should request the narrowest scope set that works, and authorization servers should display granted scopes to users. Token exchange can downscope a token for a downstream call.")
add("net", "Rate limiting algorithms", "Rate limiting uses fixed windows, sliding windows, or token buckets. Fixed windows allow bursts at window edges, sliding windows smooth that, and token buckets allow controlled bursts with a steady refill. Return 429 with a Retry-After header and document limits for API consumers.")
add("net", "CORS for browser security", "Cross origin resource sharing lets a server opt a browser into reading responses from another origin. Simple requests go straight through, others need a preflight OPTIONS exchange. Reflecting any requested origin with credentials enabled is dangerous because it lets any site make credentialed calls.")
add("net", "Session cookies and their flags", "Session cookies should be HttpOnly so scripts cannot read them, Secure so they only travel over HTTPS, and SameSite Lax or Strict to limit cross site sending. Long lived sessions need rotation on privilege change and logout that invalidates the session server side, not just deletes the cookie.")
add("net", "API key rotation without downtime", "Rotating an API key safely means issuing a second key, migrating callers to it, and revoking the old one only after observability shows zero traffic on it. Dual key windows avoid a hard cutover. Never rotate by publishing a replacement in a chat message; treat keys as credentials in a secret manager.")
add("net", "HSTS and downgrade protection", "Strict Transport Security tells browsers to use HTTPS only for the host and to remember that for max-age seconds. It prevents downgrades caused by typed http URLs or stripped links. Deploy it with a short max-age first, then raise it; the preload list requires a long max-age to remove later.")
add("net", "Certificate pinning tradeoffs", "Pinning embeds an expected certificate or key in clients so a rogue CA cannot intercept traffic. The cost is operational: rotate pins carefully with overlap windows or a compromised private key recovery forces app store emergency releases. Pinning is for high risk clients, not every API consumer.")
add("net", "WebSocket lifecycle management", "A WebSocket is a long lived bidirectional connection that needs heartbeat ping pong to detect dead peers, reconnect logic with backoff and jitter in clients, and load balancers configured for long timeouts and sticky routing where the protocol demands it. Half open connections silently kill message delivery.")
add("net", "gRPC and protocol buffers streaming", "gRPC defines services over HTTP/2 with protocol buffers and supports unary, server streaming, client streaming, and bidirectional calls. Streaming avoids polling but requires managing flow control and connection lifetime. Deadline propagation through the call chain prevents one slow dependency from stalling everything.")
add("net", "TCP congestion control basics", "TCP congestion control probes available bandwidth by increasing the window and cuts it sharply on loss. Slow start at connection beginning, congestion avoidance growth, fast recovery on duplicate acknowledgments are the core phases. BBR models bandwidth and round trip time instead of treating loss as congestion.")
add("net", "Retry storms and exponential backoff", "Retrying failed calls without backoff multiplies load exactly when the system is failing. Exponential backoff with jitter spreads retries over time and prevents synchronised retry waves. Retry only idempotent operations, cap retry attempts, and honor Retry-After headers from rate limiters.")
add("net", "Circuit breakers for failing dependencies", "A circuit breaker stops calling a dependency after its failure rate crosses a threshold, then probes with limited traffic until it recovers. Breakers turn cascading failure into fast local errors. Distinguish trip on error rate versus latency, and make the open state duration shorter than dependency restart time.")
add("net", "Service mesh data plane explained", "A service mesh injects a proxy beside each workload and moves retries, TLS, and traffic policy into that data plane. Benefits are uniform behavior across languages; costs are proxy latency, resource use, and operational complexity. Adopt a mesh for its security and traffic control features, not for fashion.")
add("net", "Zero trust network principles", "Zero trust removes implicit trust from network location: every request authenticates the caller, authorizes the action, and is encrypted regardless of subnet. Practical steps are workload identity through mTLS, authorization at the service layer, and inventory of every service to service call so policies can be written.")

# ---- observability ---------------------------------------------------------
add("obs", "Structured logging with fields", "Structured logs write events as fields, commonly JSON, instead of prose lines. Querying becomes filtering by field values such as user id and request path. Agree on field names across services, keep the payload small, and never log secrets or full tokens, which leaks into every log store copy.")
add("obs", "Log sampling for high volume systems", "Log sampling keeps a fraction of routine events while always keeping errors and slow traces. Sample deterministically by request id so a whole request appears or disappears together. Unsampled debug logging at scale costs more storage and search load than the insights it occasionally provides.")
add("obs", "RED metrics for services", "RED metrics track rate, errors, and duration per service endpoint. They are the first dashboard for any service because they answer is it up, how broken, and how slow without configuration. Alert on error rate and on duration percentile against a fixed threshold tied to user experience.")
add("obs", "Distributed tracing fundamentals", "A distributed trace follows one request through services as spans with ids and parent links. The trace exposes where latency accumulates and which hop failed. Tracing needs instrumentation at boundaries and propagation of context headers; without propagation every hop is an unrelated trace.")
add("obs", "Head based versus tail based trace sampling", "Head based sampling decides at the trace root and keeps cost fixed but can discard the one failing trace of a batch. Tail based sampling decides after completion and keeps all errors and slow traces, at the cost of buffering and a sampling backend. Many teams run head based broadly and tail based on critical paths.")
add("obs", "OpenTelemetry concepts", "OpenTelemetry standardizes traces, metrics, and logs with an SDK, an API, and the OTLP wire protocol. Instrumentation libraries emit signals into a collector that batches, samples, and exports to any backend. The exporter interface is the point that keeps vendor lock in manageable.")
add("obs", "Histogram buckets and percentile accuracy", "Histograms bucket latencies and compute percentiles from bucket counts, so accuracy depends on bucket layout. Buckets too wide make the 99th percentile jump between coarse values. Prometheus native histograms and DDSketch track finer distributions without hand tuned bucket lists.")
add("obs", "SLOs and error budgets", "A service level objective bounds how unreliable a service may be, for example 99.9 percent of requests under 300 ms over 30 days. The error budget is the allowed failure remainder. Burn rate alerts page when the budget is being spent too fast, not on every error blip.")
add("obs", "Alert fatigue causes and remedies", "Alert fatigue sets in when pages do not need a human, so on call starts ignoring everything. Remedies are paging only on symptoms users feel, deduplicating related alerts, and adding runbook links. Every page that was not actionable should end with either a fix or the alert's removal.")
add("obs", "Cardinality explosion in metrics", "Label cardinality multiplies time series: one metric with user id labels has a series per user. Exploding cardinality slows scrapes, queries, and storage until monitoring collapses. Keep high cardinality identifiers in logs and traces, and aggregate metrics to bounded label sets.")
add("obs", "Trace context propagation standards", "Propagation moves trace identifiers between processes through headers like traceparent. The W3C trace context format standardizes the header so vendors interoperate. Every hop that drops the context starts a new unrelated trace, which quietly destroys distributed debugging.")
add("obs", "Dashboard design that people use", "Useful dashboards start from a question such as is checkout healthy and show the few series that answer it, with consistent time ranges and clear units. A dashboard nobody opens during incidents is decoration; prune panels that never changed a decision.")
add("obs", "Log retention cost management", "Log retention costs grow with volume, so tier storage: hot searchable logs for days, compressed cold storage for months, and discard or sample debug tiers earlier. Set retention per source because audit logs have legal lifetimes while app debug logs do not.")
add("obs", "Correlation ids across services", "A correlation id links every log line and trace of one logical operation even where trace context is unavailable. Generate it at the edge, propagate it in headers, and include it in every structured log line. Users can then quote one id from an error screen and support can find the full journey.")
add("obs", "Continuous profiling in production", "Continuous profiling samples CPU stacks and allocations continuously with low overhead, showing which functions consume resources across versions. It catches gradual regressions that averages hide, such as a dependency upgrade that added allocations to a hot loop.")
add("obs", "Synthetic monitoring for user journeys", "Synthetic monitoring runs scripted journeys such as login and checkout from outside the network on a schedule. It catches problems real traffic cannot report yet, like an expired certificate before anyone logs in. Keep scripts few and representative because each adds load and maintenance.")
add("obs", "Choosing SLI definitions", "An SLI must reflect what users experience: served request latency measured at the edge, not internal handler timing; correctness counted on meaningful responses, not transport success. A technically green SLI that users do not feel is the most common SLO program failure.")
add("obs", "Incident timelines from telemetry", "A good incident timeline reconstructs when signals changed, when alerts fired, and when actions were taken, all from timestamps in monitoring and chat. Building it during the incident from notifications avoids postmortem arguments about when detection really happened.")
add("obs", "Blameless postmortems", "A blameless postmortem assumes everyone acted reasonably given the information they had, then examines contributing factors: missing alarms, unclear runbooks, silent dependencies. Action items get owners and dates, and a postmortem without any systemic fix is a sign the process is theatre.")
add("obs", "Observability cost budgeting", "Telemetry has a real bill: trace storage, log indexing, and metric resolution all scale with traffic. Budget observability like compute, decide what full fidelity deserves, and sample or aggregate the rest. Cost pressure applied blindly pushes teams to delete the signals that caught the last incident.")

# ---- CI/CD and delivery ----------------------------------------------------
add("cd", "Blue green deployment mechanics", "Blue green keeps two production environments and switches traffic from the old one to the new one at the load balancer. Rollback is a traffic switch back, which is fast and complete. The database schema must work with both versions during the switch, which constrains migrations.")
add("cd", "Canary releases step by step", "A canary release sends a small traffic slice to the new version, watches error rate and latency against the stable version, and grows the slice if metrics hold. Automated analysis with a fixed promotion plan removes the human latency of watching dashboards manually.")
add("cd", "Feature flags and their cleanup", "Feature flags decouple deployment from release by gating code paths at runtime. Flags accumulate debt, so every flag needs an owner, an expiry, and a removal ticket at creation. Long lived flags multiply the combinations that testing and troubleshooting must consider.")
add("cd", "Rollback strategy for deployments", "Rollback is only fast if it was planned: versioned artifacts, migrations that run forward-only, and health checks that detect the bad version automatically. Rolling back a database change often means deploying the previous code that still understands the old schema rather than reverting the schema.")
add("cd", "Build caching in CI pipelines", "Build caching stores dependency downloads and compiled outputs keyed by input hashes. Effective cache keys include the lockfile hash and compiler version. A cache that ignores source changes serves stale artifacts, while one that misses constantly is just a slow copy step.")
add("cd", "Flaky tests finding and fixing", "A flaky test passes and fails without code changes, usually from timing, shared state, or unordered collections. Quarantine flaky tests so they cannot block the pipeline, but track quarantine as a defect backlog. Retry-on-failure hides the signal you need to find the race.")
add("cd", "The test pyramid in practice", "The test pyramid argues for many fast unit tests, fewer integration tests, and a handful of end to end tests. Teams violate it when integration tests are easier to write against a running system. The cost is a slow, flaky suite that nobody trusts at release time.")
add("cd", "Consumer driven contract testing", "Contract testing verifies that a provider satisfies what each consumer actually calls, without standing up full environments. Consumers publish expectations, the provider runs them in CI. It catches breaking API changes at build time instead of in the integration environment.")
add("cd", "Container images and layer caching", "Docker images build in layers, so ordering instructions from least to most frequently changing maximizes cache reuse. Multi stage builds keep runtime images small and free of build tools. Pin base image digests for reproducibility and rebuild on schedule to pick up security patches.")
add("cd", "Semantic versioning tagging releases", "Semantic versioning signals change scope: patch for fixes, minor for backwards compatible features, major for breaking changes. Tags in git should match published artifact versions exactly, and release notes should enumerate the commits between tags so consumers can upgrade deliberately.")
add("cd", "Database migrations in CI pipelines", "Pipelines should run migrations the same way production will: forward only, with the migration applied before the new code starts. Running migrations manually by humans at deploy time invites drift between environments. Test migrations against a copy of production sized data in CI at least weekly.")
add("cd", "Artifact promotion between environments", "Artifact promotion deploys the exact binary that was tested, rebuilt nowhere. Promotion means moving the same digest through dev, staging, and production, with environment differences only in configuration. Rebuilding per environment reopens the gap between what was tested and what runs.")
add("cd", "Environment parity with containers", "Environment parity means dev, staging, and production run the same images with different configuration. Configuration belongs in environment variables or mounted secrets, never baked into images. Divergence creeps in through manual hotfixes, so parity needs an automated drift check.")
add("cd", "Secrets management for pipelines", "Pipeline secrets must be injected at runtime by the CI system, scoped per job, and masked in logs. Checking secrets into the repository, even encrypted in a script, spreads them into forks and clones. Rotate credentials that ever appeared in a build log, because logs are exported and kept.")
add("cd", "Structuring CI pipeline stages", "A pipeline should fail fast: lint and unit tests first, then build artifacts, then integration tests, then deploy stages. Long pipelines tempt engineers to skip them, so keep the critical path minutes, not hours, and parallelize everything independent.")
add("cd", "Smoke tests after deployment", "Smoke tests verify the deployed system answers a few critical requests correctly, immediately after rollout. They catch routing and configuration errors that unit tests cannot see. Run them against the live environment with synthetic traffic and roll back automatically on failure.")
add("cd", "Dark launches and shadow traffic", "A dark launch sends real traffic to a new service and discards responses, measuring capacity and failure modes with zero user risk. Shadow traffic must be marked so downstream side effects, like sending emails, do not fire. It is the safest way to load test with production shapes.")
add("cd", "Progressive delivery overview", "Progressive delivery combines canaries, feature flags, and automated analysis to release changes gradually with automatic rollback. The maturity path is deploy always, release deliberately, and let metrics, not opinions, drive the pace. Every rollback should teach the analysis rules something.")
add("cd", "Infrastructure as code drift detection", "Infrastructure as code claims the environment matches the repository; drift detection verifies it by diffing live resources against declared state on a schedule. Unmanaged console changes are the usual source. Alert on drift, then import or revert it, otherwise the state file becomes fiction.")
add("cd", "Release trains for coordinated shipping", "A release train ships whatever is ready at a fixed cadence, which disciplines integration and makes release timing predictable for every team. Features that miss the train wait for the next rather than delaying everyone. Trains pair well with feature flags that decouple merge from release.")

TOPIC_IDS = {}
TOPIC_PREFIX = {"cach": "cach", "mq": "mq", "db": "db", "net": "net", "obs": "obs", "cd": "cd"}
counters = {t: 0 for t in TOPIC_PREFIX}

DOCS = []
for topic, title, text in CORPUS:
    counters[topic] += 1
    doc_id = f"{TOPIC_PREFIX[topic]}-{counters[topic]:03d}"
    DOCS.append({"id": doc_id, "title": title, "text": text})

by_title = {d["title"]: d["id"] for d in DOCS}


def ids(*titles):
    return [by_title[t] for t in titles]


# ---------------------------------------------------------------------------
# Reviewed cases. Each tuple:
#   (query, difficulty, relevant titles, graded (title->grade) or None,
#    expected evidence phrases, reference answer or None, notes)
# Queries and labels were authored together with the corpus and cross-checked
# against the document text above.
# ---------------------------------------------------------------------------
REVIEWED_CASES = [
    # ---- EASY: strong keyword overlap -------------------------------------
    ("What Cache-Control directives control HTTP caching?", "EASY", ids("HTTP cache headers explained"), None,
     ["max-age"], None, "Directly names the header family covered by the doc."),
    ("How does Redis evict keys when maxmemory is reached?", "EASY", ids("Redis maxmemory policies and eviction"), None,
     ["allkeys-lru"], None, "Redis eviction policy vocabulary matches title and text."),
    ("How do I configure connection pooling for my database?", "EASY", ids("Connection pooling configuration"), None,
     ["pool too small"], None, ""),
    ("How can I reduce consumer lag in my streaming pipeline?", "EASY", ids("Consumer lag and how to reduce it"), None,
     ["partition count"], None, ""),
    ("What does the visibility timeout do in SQS?", "EASY", ids("SQS visibility timeout explained"), None,
     ["reappears after the visibility timeout"], None, ""),
    ("How do I safely rotate an API key without downtime?", "EASY", ids("API key rotation without downtime"), None,
     ["second key"], None, ""),
    ("What are the benefits of HTTP/2 multiplexing?", "EASY", ids("HTTP/2 multiplexing benefits"), None,
     ["head of line"], None, ""),
    ("How does write-ahead logging protect against crashes?", "EASY", ids("Write ahead logging explained"), None,
     ["replays the log"], None, ""),
    ("What is a dead letter queue used for?", "EASY", ids("Dead letter queues in practice"), None,
     ["repeatedly fail processing"], None, ""),
    ("How does the transactional outbox pattern work?", "EASY", ids("Transactional outbox pattern"), None,
     ["one local transaction"], None, ""),
    ("What is a covering index and when does it help?", "EASY", ids("Covering indexes and index only scans"), None,
     ["index only scan"], None, ""),
    ("How does the TLS 1.3 handshake reduce round trips?", "EASY", ids("The TLS 1.3 handshake"), None,
     ["one round trip"], None, ""),
    ("How do I prevent alert fatigue for my on-call team?", "EASY", ids("Alert fatigue causes and remedies"), None,
     ["paging only on symptoms"], None, ""),
    ("What is a blue-green deployment?", "EASY", ids("Blue green deployment mechanics"), None,
     ["two production environments"], None, ""),
    ("How does stale-while-revalidate work?", "EASY", ids("Stale while revalidate pattern"), None,
     ["refreshing it in the background"], None, ""),
    ("What causes a cardinality explosion in metrics?", "EASY", ids("Cardinality explosion in metrics"), None,
     ["time series"], None, ""),
    ("How does log compaction differ from time-based retention in Kafka?", "EASY", ids("Log compaction versus TTL retention"), None,
     ["newest record per key"], None, ""),
    ("What does SameSite do for session cookies?", "EASY", ids("Session cookies and their flags"), None,
     ["SameSite"], None, ""),
    ("How does the slow query log help me tune a database?", "EASY", ids("Using the slow query log"), None,
     ["normalized statement shape"], None, ""),
    ("What is a canary release?", "EASY", ids("Canary releases step by step"), None,
     ["small traffic slice"], None, ""),

    # ---- HARD: paraphrase / synonyms, weak lexical overlap -----------------
    ("Why do my workers all hit the database at once when a popular entry expires?", "HARD", ids("Cache stampede and how to prevent it"), None,
     ["request coalescing"], None, "Paraphrase: 'stampede' never appears; description-based."),
    ("My API latency jumped after we added labels with user IDs to our metrics. What is wrong?", "HARD", ids("Cardinality explosion in metrics"), None,
     ["series per user"], None, "Describes symptom, not the term."),
    ("Users sometimes see someone else's data after we added read replicas. Why?", "HARD", ids("Read replicas and replication lag"), None,
     ["seconds behind"], None, ""),
    ("Our nightly batch job starts the same expensive report from every instance at midnight. How do we stop that?", "HARD", ids("Preventing dogpile effects on batch jobs"), None,
     ["jitter in schedules"], None, ""),
    ("How can a hostile webpage make other users execute a request as themselves through our cache?", "HARD", ids("Web cache poisoning attacks"), None,
     ["unkeyed inputs"], None, ""),
    ("We keep reprocessing the same Kafka records after timeouts. What property should our consumers have?", "HARD", ids("Idempotent consumers design"), None,
     ["deduplication table"], None, ""),
    ("How do I stop a single broken record from blocking my queue forever?", "HARD", ids("Handling poison messages"), None,
     ["delivery attempts"], None, ""),
    ("Our microservice calls keep hanging when a dependency is slow to start. How do we fail fast instead?", "HARD", ids("Circuit breakers for failing dependencies"), None,
     ["failure rate crosses a threshold"], None, ""),
    ("How do I keep browser scripts from stealing our users' login cookie?", "HARD", ids("Session cookies and their flags"), None,
     ["HttpOnly"], None, ""),
    ("The API slows down at exactly the top of every hour. Could our rate limiter be the cause?", "HARD", ids("Rate limiting algorithms"), None,
     ["bursts at window edges"], None, ""),
    ("After a deploy, disk usage on the database grows until we restart. What is filling it?", "HARD", ids("Vacuum and dead tuples in PostgreSQL"), None,
     ["dead tuples"], None, ""),
    ("How do I let partners integrate with our API without giving them full account access?", "HARD", ids("OAuth scopes and least privilege"), None,
     ["narrowest scope set"], None, ""),
    ("Requests fail in waves every time the primary database blips. What client-side pattern helps?", "HARD", ids("Retry storms and exponential backoff"), None,
     ["jitter spreads retries"], None, ""),
    ("Our service mesh adoption made requests slower. What is the expected overhead of the sidecar model?", "HARD", ids("Service mesh data plane explained"), None,
     ["proxy latency"], None, ""),
    ("How can I tell whether my monitoring bill is being spent on signals anyone reads?", "HARD", ids("Observability cost budgeting"), None,
     ["full fidelity"], None, ""),

    # ---- ORDERING_SENSITIVE: best answer must outrank related doc ----------
    ("How should I cache data that changes every few seconds in a stock ticker?", "ORDERING_SENSITIVE",
     ids("Choosing TTL values for cached data", "Multi tier caching in web applications"),
     {("Choosing TTL values for cached data"): 3, ("Multi tier caching in web applications"): 1},
     ["short TTL"], None, "TTL doc is the direct answer; multi-tier doc is context only."),
    ("How do I protect internal service traffic in a zero-trust way?", "ORDERING_SENSITIVE",
     ids("Zero trust network principles", "Mutual TLS for service to service calls"),
     {"Zero trust network principles": 3, "Mutual TLS for service to service calls": 1},
     ["every request authenticates the caller"], None, "Zero trust is the concept; mTLS is one mechanism."),
    ("How do I keep my monitoring costs under control?", "ORDERING_SENSITIVE",
     ids("Observability cost budgeting", "Log retention cost management"),
     {"Observability cost budgeting": 3, "Log retention cost management": 1},
     ["Budget observability like compute"], None, ""),
    ("What is the safest way to roll out a rewrite of our checkout service?", "ORDERING_SENSITIVE",
     ids("Progressive delivery overview", "Blue green deployment mechanics"),
     {"Progressive delivery overview": 3, "Blue green deployment mechanics": 1},
     ["release deliberately"], None, ""),
    ("How do I make my cache consistent across a cluster of nodes?", "ORDERING_SENSITIVE",
     ids("Distributed cache coherence problems", "Cache invalidation strategies"),
     {"Distributed cache coherence problems": 3, "Cache invalidation strategies": 1},
     ["invalidating one copy does not remove the others"], None, ""),
    ("Which Kafka retention mode should back a materialized state store?", "ORDERING_SENSITIVE",
     ids("Kafka retention and log compaction", "Log compaction versus TTL retention"),
     {"Kafka retention and log compaction": 3, "Log compaction versus TTL retention": 1},
     ["changelog"], None, ""),
    ("How do I define service level objectives my users actually feel?", "ORDERING_SENSITIVE",
     ids("Choosing SLI definitions", "SLOs and error budgets"),
     {"Choosing SLI definitions": 3, "SLOs and error budgets": 1},
     ["served request latency measured at the edge"], None, ""),
    ("How should I load test with production traffic safely?", "ORDERING_SENSITIVE",
     ids("Dark launches and shadow traffic", "Synthetic monitoring for user journeys"),
     {"Dark launches and shadow traffic": 3, "Synthetic monitoring for user journeys": 1},
     ["discards responses"], None, ""),
    ("What is the best way to prevent duplicate side effects from redelivered messages?", "ORDERING_SENSITIVE",
     ids("Idempotent consumers design", "At least once delivery semantics"),
     {"Idempotent consumers design": 3, "At least once delivery semantics": 1},
     ["same result no matter how many times"], None, ""),
    ("How do I debug why one user's request is slow across many services?", "ORDERING_SENSITIVE",
     ids("Distributed tracing fundamentals", "Correlation ids across services"),
     {"Distributed tracing fundamentals": 3, "Correlation ids across services": 1},
     ["spans with ids and parent links"], None, ""),
    ("How should I structure my test suite so it stays fast?", "ORDERING_SENSITIVE",
     ids("The test pyramid in practice", "Structuring CI pipeline stages"),
     {"The test pyramid in practice": 3, "Structuring CI pipeline stages": 1},
     ["many fast unit tests"], None, ""),
    ("How do I make sure dev and production behave the same?", "ORDERING_SENSITIVE",
     ids("Environment parity with containers", "Artifact promotion between environments"),
     {"Environment parity with containers": 3, "Artifact promotion between environments": 1},
     ["same images with different configuration"], None, ""),

    # ---- AMBIGUOUS: overlapping evidence, partial relevance ----------------
    ("How do I cache responses safely?", "AMBIGUOUS",
     ids("HTTP cache headers explained", "Web cache poisoning attacks", "Designing cache keys"),
     None, ["Cache-Control"], None,
     "Three docs partially cover 'caching safely': headers, poisoning, keys."),
    ("How should I handle messages that fail processing?", "AMBIGUOUS",
     ids("Dead letter queues in practice", "Handling poison messages", "Replaying messages from a dead letter queue"),
     None, ["dead letter"], None,
     "DLQ design, poison handling, and replay overlap; no single right doc."),
    ("What should I know about database indexes?", "AMBIGUOUS",
     ids("B-tree index internals", "Covering indexes and index only scans", "How a query planner chooses plans"),
     None, ["logarithmic page reads"], None,
     "Broad query; three index-related docs are all partially relevant."),
    ("How do I keep my container images secure and small?", "AMBIGUOUS",
     ids("Container images and layer caching", "Secrets management for pipelines"),
     None, ["Multi stage builds"], None, ""),
    ("How can I make my retries not make an outage worse?", "AMBIGUOUS",
     ids("Retry storms and exponential backoff", "Circuit breakers for failing dependencies"),
     None, ["jitter spreads retries"], None,
     "Backoff and breakers both answer 'fail-safe calling'; overlapping ground."),
    ("What options exist for delivering messages later?", "AMBIGUOUS",
     ids("Delayed and scheduled messages", "SQS visibility timeout explained"),
     None, ["delay topic"], None, ""),
    ("How do I watch one request across my whole system?", "AMBIGUOUS",
     ids("Distributed tracing fundamentals", "Trace context propagation standards", "Correlation ids across services"),
     None, ["trace identifiers"], None, "Three docs cover propagation aspects of one problem."),
    ("What should I consider before sharding or partitioning my database?", "AMBIGUOUS",
     ids("Sharding a relational database", "Table partitioning strategies"),
     None, ["partition key"], None, "Sharding and partitioning are close cousins; both partially answer."),

    # ---- MULTI_RELEVANT: 2-4 relevant docs, recall-focused -----------------
    ("Which tools and patterns let me ship a feature gradually and turn it off quickly?", "MULTI_RELEVANT",
     ids("Feature flags and their cleanup", "Canary releases step by step", "Dark launches and shadow traffic"),
     None, ["runtime", "small traffic slice"], None, "Three distinct rollout mechanisms are relevant."),
    ("What are the ways caching can make my system faster?", "MULTI_RELEVANT",
     ids("Multi tier caching in web applications", "Cache warming for cold starts", "Cache hit ratio as an operational metric"),
     None, ["Redis"], None, ""),
    ("How do I deal with duplicates and ordering guarantees in message processing?", "MULTI_RELEVANT",
     ids("Message ordering guarantees", "At least once delivery semantics", "Idempotent consumers design"),
     None, ["per partition"], None, ""),
    ("What should I monitor to know my service is healthy?", "MULTI_RELEVANT",
     ids("RED metrics for services", "SLOs and error budgets", "Synthetic monitoring for user journeys"),
     None, ["rate, errors, and duration"], None, ""),
    ("How do I keep credentials out of my code and logs?", "MULTI_RELEVANT",
     ids("Secrets management for pipelines", "Structured logging with fields"),
     None, ["masked in logs"], None, ""),
    ("What is involved in running a large Kafka deployment?", "MULTI_RELEVANT",
     ids("Kafka partitioning fundamentals", "Kafka retention and log compaction", "MirrorMaker for cross cluster replication"),
     None, ["append only log"], None, ""),
    ("How can PostgreSQL tables bloat and how do I fix it?", "MULTI_RELEVANT",
     ids("Vacuum and dead tuples in PostgreSQL", "B-tree index internals"),
     None, ["autovacuum"], None, ""),
    ("What is involved in securing a browser-facing API?", "MULTI_RELEVANT",
     ids("CORS for browser security", "HSTS and downgrade protection", "Rate limiting algorithms"),
     None, ["preflight"], None, ""),
    ("How do I make deployments reversible and safe?", "MULTI_RELEVANT",
     ids("Rollback strategy for deployments", "Blue green deployment mechanics", "Database migrations in CI pipelines"),
     None, ["forward-only"], None, ""),
    ("What should I log and trace to debug production issues?", "MULTI_RELEVANT",
     ids("Structured logging with fields", "Correlation ids across services", "Distributed tracing fundamentals"),
     None, ["trace context"], None, ""),
    ("How do I protect against a cache being abused as an attack vector?", "MULTI_RELEVANT",
     ids("Web cache poisoning attacks", "Designing cache keys"),
     None, ["cache key"], None, ""),
    ("What techniques improve the throughput of my consumers?", "MULTI_RELEVANT",
     ids("Batch consumption tradeoffs", "Consumer lag and how to reduce it"),
     None, ["commit overhead"], None, ""),

    # ---- UNANSWERABLE: no relevant corpus document -------------------------
    ("How do I schedule Kubernetes pods across zones?", "UNANSWERABLE", [], None, [], None,
     "Orchestration scheduling is not covered by the corpus."),
    ("What is the best way to fine-tune a large language model?", "UNANSWERABLE", [], None, [], None,
     "Model training is not covered."),
    ("How does WebAssembly sandboxing work?", "UNANSWERABLE", [], None, [], None, ""),
    ("How do I compress images for faster page loads?", "UNANSWERABLE", [], None, [], None,
     "Image optimization is not covered."),
    ("What is the Rust borrow checker doing?", "UNANSWERABLE", [], None, [], None, ""),
    ("How do I set up GraphQL federation across teams?", "UNANSWERABLE", [], None, [], None, ""),
    ("How does quantum key distribution work?", "UNANSWERABLE", [], None, [], None, ""),
    ("What is the best database for a vector search workload?", "UNANSWERABLE", [], None, [], None,
     "Vector databases are not covered."),
    ("How do I configure Bluetooth pairing for IoT devices?", "UNANSWERABLE", [], None, [], None, ""),
    ("How does the JVM garbage collector choose generations?", "UNANSWERABLE", [], None, [], None, ""),
    ("How do I write map-reduce jobs for log analysis?", "UNANSWERABLE", [], None, [], None, ""),
    ("What video encoding bitrate should I use for streaming?", "UNANSWERABLE", [], None, [], None, ""),

    # ---- EASY extras for volume --------------------------------------------
    ("How does a fanout exchange route messages in RabbitMQ?", "EASY", ids("RabbitMQ topic and fanout exchanges"), None,
     ["copies each message"], None, ""),
    ("What is the difference between optimistic and pessimistic locking?", "EASY", ids("Optimistic versus pessimistic locking"), None,
     ["version and updates fail"], None, ""),
    ("How does a circuit breaker protect my service?", "EASY", ids("Circuit breakers for failing dependencies"), None,
     ["fast local errors"], None, ""),
    ("What is a synthetic monitoring check?", "EASY", ids("Synthetic monitoring for user journeys"), None,
     ["scripted journeys"], None, ""),
    ("How do I keep my git tags consistent with released versions?", "EASY", ids("Semantic versioning tagging releases"), None,
     ["commits between tags"], None, ""),
    ("How does tail-based sampling decide which traces to keep?", "EASY", ids("Head based versus tail based trace sampling"), None,
     ["after completion"], None, ""),
    ("What does the Vary header control in caching?", "EASY", ids("HTTP cache headers explained"), None,
     ["request headers"], None, ""),
    ("How does MirrorMaker replicate between Kafka clusters?", "EASY", ids("MirrorMaker for cross cluster replication"), None,
     ["preserves partitioning"], None, ""),
    ("What is a smoke test in a deployment pipeline?", "EASY", ids("Smoke tests after deployment"), None,
     ["routing and configuration errors"], None, ""),
    ("How does consistent hashing help load balancers?", "EASY", ids("Load balancer algorithms"), None,
     ["same backend across topology changes"], None, ""),
    ("What does the outbox pattern solve?", "EASY", ids("Transactional outbox pattern"), None,
     ["dual writes"], None, ""),
    ("How does autocomplete-style relevance tuning relate to my database's full-text search?", "EASY",
     ids("Full text search in relational databases"), None, ["ranking and dictionaries"], None, ""),
]

# ---------------------------------------------------------------------------
# Generated candidate cases (auto-derived, UNREVIEWED). The generator takes a
# document title, strips a trailing clause, and turns it into a keyword query.
# Relevance is assumed to be the source document only. These exist to exercise
# the unreviewed-data handling; they are never aggregated with reviewed labels.
# ---------------------------------------------------------------------------


def make_generated_cases(n):
    """Derive n candidate cases mechanically from document titles."""
    cases = []
    picked = [d for d in DOCS if d["title"].split()[0].lower() not in ("the", "a", "an")][:n]
    for d in picked:
        title_words = re.sub(r"[^a-z0-9 ]", "", d["title"].lower()).split()
        keywords = " ".join(title_words[:4])
        cases.append({
            "query": keywords,
            "difficulty": "EASY",
            "relevantDocIds": [d["id"]],
            "labelStatus": "GENERATED_UNREVIEWED",
            "notes": "Auto-derived from title keywords; relevance assumed, not verified by a human.",
        })
    return cases


def build():
    cases = []
    n_reviewed = 0
    for (query, difficulty, relevant, graded, evidence, answer, notes) in REVIEWED_CASES:
        judgments = None
        if graded:
            judgments = [{"docId": by_title[t], "grade": g, "provenance": "HUMAN_REVIEW"}
                         for t, g in graded.items()]
        cases.append({
            "id": f"q{len(cases)+1:03d}",
            "query": query,
            "difficulty": difficulty,
            "relevantDocIds": relevant,
            "gradedJudgments": judgments,
            "expectedEvidence": evidence,
            "expectedCitations": list(relevant),
            "referenceAnswer": answer,
            "labelStatus": "REVIEWED",
            "notes": notes,
        })
        n_reviewed += 1

    for g in make_generated_cases(10):
        cases.append({
            "id": f"g{len(cases)+1:03d}",
            "query": g["query"],
            "difficulty": g["difficulty"],
            "relevantDocIds": g["relevantDocIds"],
            "gradedJudgments": None,
            "expectedEvidence": [],
            "expectedCitations": list(g["relevantDocIds"]),
            "referenceAnswer": None,
            "labelStatus": g["labelStatus"],
            "notes": g["notes"],
        })

    dataset = {
        "formatVersion": "1.0",
        "datasetId": "starter-retrieval-v1",
        "name": "Starter retrieval evaluation dataset",
        "description": ("Reviewed starter dataset of query/evidence pairs over a synthetic "
                        "infrastructure-engineering corpus. Includes easy and paraphrase "
                        "(hard) queries, multi-relevant cases, ambiguous overlapping "
                        "evidence, ordering-sensitive cases with graded judgments, and "
                        "unanswerable queries. Generated candidate cases are included "
                        "separately and flagged unreviewed."),
        "corpusRef": "datasets/corpus/docs.jsonl",
        "review": {
            "reviewedBy": "dataset author (manual review pass)",
            "reviewedAt": "2026-12-04",
            "reviewNotes": ("Every REVIEWED case's relevantDocIds, gradedJudgments, and "
                            "expectedEvidence phrases were checked against the actual text "
                            "of the referenced corpus documents during authoring. "
                            "GENERATED_UNREVIEWED cases were derived mechanically from "
                            "titles and are NOT verified."),
            "reviewedCaseCount": n_reviewed,
            "unreviewedCaseCount": len(cases) - n_reviewed,
        },
        "cases": cases,
    }

    DOCS_OUT.parent.mkdir(parents=True, exist_ok=True)
    with open(DOCS_OUT, "w", encoding="utf-8") as f:
        for d in DOCS:
            f.write(json.dumps(d) + "\n")
    DATASET_OUT.parent.mkdir(parents=True, exist_ok=True)
    with open(DATASET_OUT, "w", encoding="utf-8") as f:
        json.dump(dataset, f, indent=2)

    # ---- self checks (fail the build on authoring mistakes) ---------------
    assert len(DOCS) == 120, f"expected 120 docs, got {len(DOCS)}"
    assert len(cases) >= 100, f"expected >= 100 cases, got {len(cases)}"
    counts = {}
    for c in cases:
        counts[c["difficulty"]] = counts.get(c["difficulty"], 0) + 1
    for d in ("EASY", "HARD", "ORDERING_SENSITIVE", "AMBIGUOUS", "MULTI_RELEVANT", "UNANSWERABLE"):
        assert counts.get(d, 0) >= 8, f"too few {d} cases: {counts}"

    # evidence phrases must exist in the cited documents' text (review check)
    doc_text = {d["id"]: (d["title"] + "\n" + d["text"]).lower() for d in DOCS}
    failures = []
    for c in cases:
        if c["labelStatus"] != "REVIEWED":
            continue
        for phrase in c["expectedEvidence"]:
            if not any(phrase.lower() in doc_text[doc_id] for doc_id in c["relevantDocIds"]):
                failures.append((c["id"], phrase))
    if failures:
        raise SystemExit("Evidence phrases not found in cited docs: " + str(failures))

    print(f"docs={len(DOCS)} cases={len(cases)} reviewed={n_reviewed} "
          f"generated={len(cases)-n_reviewed}")
    print("difficulty mix:", counts)


if __name__ == "__main__":
    if "--check" in sys.argv:
        # CI check: regenerate in memory and compare against the committed files.
        before_docs = DOCS_OUT.read_text(encoding="utf-8") if DOCS_OUT.exists() else ""
        before_ds = DATASET_OUT.read_text(encoding="utf-8") if DATASET_OUT.exists() else ""
        build()
        after_docs = DOCS_OUT.read_text(encoding="utf-8")
        after_ds = DATASET_OUT.read_text(encoding="utf-8")
        if before_docs != after_docs or before_ds != after_ds:
            sys.exit("check failed: committed dataset differs from the generator output; "
                     "run scripts/build-dataset.py and review the diff")
        print("check ok: committed dataset matches the generator")
    else:
        build()
