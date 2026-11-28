package com.opendictate.app.network

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.agent.config.AIAgentConfig
import ai.koog.agents.core.agent.functionalStrategy
import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.ToolDescriptor
import ai.koog.agents.core.tools.ToolException
import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.http.client.KoogHttpClient
import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.executor.clients.anthropic.AnthropicClientSettings
import ai.koog.prompt.executor.clients.anthropic.AnthropicLLMClient
import ai.koog.prompt.executor.clients.anthropic.AnthropicParams
import ai.koog.prompt.executor.clients.openai.OpenAIClientSettings
import ai.koog.prompt.executor.clients.openai.OpenAILLMClient
import ai.koog.prompt.executor.clients.openai.OpenAIResponsesParams
import ai.koog.prompt.executor.clients.openai.base.OpenAICompatibleToolDescriptorSchemaGenerator
import ai.koog.prompt.executor.clients.openai.base.models.ReasoningEffort
import ai.koog.prompt.executor.clients.openai.models.OpenAIInclude
import ai.koog.prompt.executor.clients.openai.models.ReasoningConfig
import ai.koog.prompt.executor.llms.MultiLLMPromptExecutor
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.MessagePart
import ai.koog.prompt.params.LLMParams
import ai.koog.serialization.JSONElement
import ai.koog.serialization.JSONObject as KoogJSONObject
import ai.koog.serialization.JSONPrimitive
import ai.koog.serialization.JSONSerializer
import ai.koog.serialization.kotlinx.toKotlinxJsonObject
import ai.koog.serialization.typeToken
import arrow.core.Either
import com.opendictate.app.model.AssistantCommand
import com.opendictate.app.model.AnthropicMessages
import com.opendictate.app.model.AssistantFunction
import com.opendictate.app.model.TextApiProtocol
import com.opendictate.app.model.DictationError
import com.opendictate.app.model.ToolAnswer
import com.opendictate.app.model.ToolSearch
import kotlin.reflect.KClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.serializer
import org.json.JSONObject

/** How one tool call of a spoken command ended; [error] is set when its server could not be used. */
data class ToolCallOutcome(val function: AssistantFunction, val answer: ToolAnswer, val isError: Boolean, val error: McpError? = null)

/** What a command came to: every tool call, in the order they ended, and any words the model wrote. */
data class AssistantRun(val calls: List<ToolCallOutcome>, val reply: Either<DictationError, String>)

/**
 * Runs a spoken command as a Koog agent over the user's MCP tools. Koog turns the calls the model
 * makes into tool executions and runs the calls of one turn in parallel. The model says with each
 * call whether it needs the answer ([AssistantCommand.THEN]): when no call of a turn does, the
 * command ends there, after one request for a plain command, and the answers stay on the phone.
 * Otherwise Koog sends the answers the model asked for and it goes on.
 *
 * Koog's OpenAI or Anthropic client builds the requests and reads the answers; [send] carries
 * them, so a command uses the same route as the rest of the text model: the API key, the ChatGPT
 * plan or the user's own server. [protocol] is the wire format of that route.
 */
internal class AssistantAgent(
    private val functions: List<AssistantFunction>,
    private val modelId: String,
    private val send: suspend (JSONObject) -> Either<DictationError, JSONObject>,
    private val callTool: suspend (AssistantFunction, String) -> Either<McpError, McpCallResult>,
    private val protocol: TextApiProtocol = TextApiProtocol.OPENAI,
    private val toolSearch: Boolean = true,
) {
    suspend fun run(command: String): AssistantRun {
        val calls = Calls()
        val (provider, client, model) = when (protocol) {
            TextApiProtocol.OPENAI -> Triple(LLMProvider.OpenAI, OpenAILLMClient(
                // The transport authorizes each request itself, with a key or a plan token.
                apiKey = "",
                settings = OpenAIClientSettings(),
                httpClientFactory = TransportFactory(send, ToolSearch.forFunctions(functions).takeIf { toolSearch }, AssistantCommand::withLenientTools),
                toolsConverter = ServerSchemas(functions),
            ), LLModel(LLMProvider.OpenAI, modelId, CAPABILITIES))
            TextApiProtocol.ANTHROPIC -> {
                val model = LLModel(LLMProvider.Anthropic, modelId, ANTHROPIC_CAPABILITIES)
                Triple(LLMProvider.Anthropic, AnthropicLLMClient(
                    apiKey = "",
                    // Koog names each model's API identifier; the user's model is its own.
                    settings = AnthropicClientSettings(modelVersionsMap = mapOf(model to modelId)),
                    httpClientFactory = TransportFactory(send, search = null) { AnthropicMessages.agentRequest(it, schemas) },
                ), model)
            }
        }
        val agent = AIAgent(
            promptExecutor = MultiLLMPromptExecutor(mapOf(provider to client)),
            agentConfig = AIAgentConfig(
                prompt = prompt("spoken-command", if (protocol == TextApiProtocol.ANTHROPIC) ANTHROPIC_PARAMS else PARAMS) {
                    system(AssistantCommand.instructions(functions))
                },
                model = model,
                maxAgentIterations = MAX_ITERATIONS,
            ),
            strategy = strategy,
            toolRegistry = ToolRegistry.builder().tools(functions.map { ServerTool(it, calls) }).build(),
        )
        val reply = Either.catch { agent.run(command) }.mapLeft { error ->
            if (error is CancellationException) throw error
            generateSequence(error) { it.cause }.firstNotNullOfOrNull { (it as? ModelRequestFailed)?.error }
                ?: DictationError.InvalidResponse
        }
        return AssistantRun(calls.all(), reply)
    }

    private val schemas = functions.associate { it.name to it.tool.schemaJson }

    private fun continues(call: MessagePart.Tool.Call) =
        schemas[call.tool]?.let { AssistantCommand.call(call.args, it).continues } == true

    /**
     * Asks the model and runs every call of its turn in parallel. The answers go back, and the model
     * goes on, only while some call asked for its answer, [AssistantCommand.MAX_ROUNDS] times at most.
     */
    private val strategy = functionalStrategy<String, String>("spoken-command") { command ->
        var response = requestLLM(command)
        var rounds = 0
        while (true) {
            val toolCalls = getToolCalls(response)
            if (toolCalls.isEmpty()) break
            val results = executeTools(toolCalls, parallelTools = true)
            if (rounds == AssistantCommand.MAX_ROUNDS || toolCalls.none(::continues)) break
            response = sendToolResults(results)
            rounds++
        }
        getTextParts(response).joinToString("") { it.text }.trim()
    }

    /** The calls of one command, filled from parallel tool executions. */
    private class Calls {
        private val mutex = Mutex()
        private val outcomes = mutableListOf<ToolCallOutcome>()
        private var started = 0

        /** Reserves a call; false once the command has used up [AssistantCommand.MAX_CALLS]. */
        suspend fun start(): Boolean = mutex.withLock { (started < AssistantCommand.MAX_CALLS).also { if (it) started++ } }

        suspend fun add(outcome: ToolCallOutcome) = mutex.withLock { outcomes += outcome }

        suspend fun all(): List<ToolCallOutcome> = mutex.withLock { outcomes.toList() }
    }

    /**
     * One MCP tool as Koog sees it. Arguments pass through as the model wrote them, without the
     * app's own. What [execute] returns reaches the model only when its turn continues: the answer
     * for a call that asked for it, and no more than whether it worked for the others. A failure is
     * a [ToolException], which Koog passes on as a failed call without logging it.
     */
    private inner class ServerTool(private val function: AssistantFunction, private val calls: Calls) : Tool<KoogJSONObject, String>(
        argsType = typeToken<KoogJSONObject>(),
        resultType = typeToken<String>(),
        descriptor = ToolDescriptor(function.name, AssistantCommand.description(function)),
    ) {
        override fun decodeArgs(rawArgs: KoogJSONObject, serializer: JSONSerializer): KoogJSONObject = rawArgs

        override fun encodeResult(result: String, serializer: JSONSerializer): JSONElement = JSONPrimitive.of(result)

        override fun encodeResultToString(result: String, serializer: JSONSerializer): String = result

        override suspend fun execute(args: KoogJSONObject): String {
            if (!calls.start()) throw ToolException.ValidationFailure(LIMIT_REACHED)
            val call = AssistantCommand.call(args.toKotlinxJsonObject().toString(), function.tool.schemaJson)
            return callTool(function, call.argumentsJson).fold(
                { error ->
                    calls.add(ToolCallOutcome(function, ToolAnswer(null, null), isError = true, error = error))
                    throw ToolException.ValidationFailure(if (call.continues) unavailable(error) else FAILED)
                },
                { result ->
                    calls.add(ToolCallOutcome(function, AssistantCommand.answer(result.text), result.isError))
                    val output = if (call.continues) AssistantCommand.toolOutput(result.text) else if (result.isError) FAILED else SHOWN
                    if (result.isError) throw ToolException.ValidationFailure(output)
                    output
                },
            )
        }
    }

    /** Sends each tool's schema as its server wrote it; Koog's own descriptors cannot express all of JSON Schema. */
    private class ServerSchemas(functions: List<AssistantFunction>) : OpenAICompatibleToolDescriptorSchemaGenerator() {
        private val schemas = functions.associate { it.name to it.tool.schemaJson }

        override fun generate(toolDescriptor: ToolDescriptor): JsonObject {
            val schema = schemas[toolDescriptor.name] ?: return super.generate(toolDescriptor)
            return Json.parseToJsonElement(AssistantCommand.parameters(schema).toString()).jsonObject
        }
    }

    /** [prepare] gives Koog's requests their final form, before [search] defers a long OpenAI tool list. */
    private class TransportFactory(
        private val send: suspend (JSONObject) -> Either<DictationError, JSONObject>,
        private val search: ToolSearch?,
        private val prepare: (JSONObject) -> JSONObject,
    ) : KoogHttpClient.Factory {
        override fun create(
            clientName: String,
            baseUrl: String,
            headers: Map<String, String>,
            queryParameters: Map<String, String>,
            requestTimeoutMillis: Long,
            connectTimeoutMillis: Long,
            socketTimeoutMillis: Long,
            json: Json,
        ): KoogHttpClient = Transport(clientName, json, send, search, prepare)
    }

    /** Carries Koog's requests, through [search] for a long OpenAI tool list; nothing else in Koog's client is used. */
    private class Transport(
        override val clientName: String,
        private val json: Json,
        private val send: suspend (JSONObject) -> Either<DictationError, JSONObject>,
        private val search: ToolSearch?,
        private val prepare: (JSONObject) -> JSONObject,
    ) : KoogHttpClient {
        @OptIn(InternalSerializationApi::class)
        override suspend fun <T : Any, R : Any> post(
            path: String,
            requestBody: T,
            requestBodyType: KClass<T>,
            responseType: KClass<R>,
            parameters: Map<String, String>,
            headers: Map<String, String>,
        ): R {
            val body = requestBody as? String ?: throw UnsupportedOperationException("Only serialized requests are sent")
            val request = prepare(JSONObject(body)).let { search?.request(it) ?: it }
            val response = send(request).fold({ throw ModelRequestFailed(it) }, { search?.response(it) ?: it })
            // Koog requires a Responses answer to echo its text format, which proxies translating other models may leave out.
            if (response.has("output") && !response.has("text")) response.put("text", JSONObject().put("format", JSONObject().put("type", "text")))
            return json.decodeFromString(responseType.serializer(), response.toString())
        }

        override suspend fun <R : Any> get(path: String, responseType: KClass<R>, parameters: Map<String, String>, headers: Map<String, String>): R =
            throw UnsupportedOperationException()

        override fun <T : Any, R : Any, O : Any> sse(
            path: String,
            requestBody: T,
            requestBodyType: KClass<T>,
            dataFilter: (String?) -> Boolean,
            decodeStreamingResponse: (String) -> R,
            processStreamingChunk: (R) -> O?,
            parameters: Map<String, String>,
            headers: Map<String, String>,
        ): Flow<O> = throw UnsupportedOperationException()

        override fun <T : Any> lines(
            path: String,
            requestBody: T,
            requestBodyType: KClass<T>,
            parameters: Map<String, String>,
            headers: Map<String, String>,
        ): Flow<String> = throw UnsupportedOperationException()

        override fun close() = Unit
    }

    /** A model request that failed in the app's transport, carried through Koog to [run]. */
    private class ModelRequestFailed(val error: DictationError) : Exception()

    private companion object {
        const val MAX_ITERATIONS = 50
        const val LIMIT_REACHED = "The app allows no more tool calls for this command."
        const val SHOWN = "The call was made; its answer is shown to the user."
        const val FAILED = "The call failed; the error is shown to the user."

        val CAPABILITIES = listOf(LLMCapability.Tools, LLMCapability.Thinking, LLMCapability.OpenAIEndpoint.Responses)

        // Thinking blocks come back with their signatures and go back unchanged with the tool answers.
        val ANTHROPIC_CAPABILITIES = listOf(LLMCapability.Completion, LLMCapability.Tools, LLMCapability.Thinking)

        // Claude makes parallel calls by default; the effort is set in [AnthropicMessages.agentRequest].
        val ANTHROPIC_PARAMS = AnthropicParams(toolChoice = LLMParams.ToolChoice.Auto)

        // Without stored responses, reasoning carries over between turns only in encrypted form.
        val PARAMS = OpenAIResponsesParams(
            toolChoice = LLMParams.ToolChoice.Auto,
            parallelToolCalls = true,
            reasoning = ReasoningConfig(effort = ReasoningEffort.LOW),
            include = listOf(OpenAIInclude.REASONING_ENCRYPTED_CONTENT),
            store = false,
        )

        fun unavailable(error: McpError): String = when (error) {
            McpError.SignInNeeded -> "The server needs the user to sign in again in the app's settings."
            is McpError.Unreachable -> "The server could not be reached."
            is McpError.Failed -> "The server could not carry out the call."
        }
    }
}
