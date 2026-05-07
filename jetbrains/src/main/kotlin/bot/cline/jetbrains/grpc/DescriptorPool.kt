package bot.cline.jetbrains.grpc

import com.google.protobuf.DescriptorProtos.FileDescriptorProto
import com.google.protobuf.DescriptorProtos.FileDescriptorSet
import com.google.protobuf.Descriptors

/**
 * In-memory index over the cline + host proto descriptors.
 *
 * The pool is built from a `descriptor_set.pb` produced by `protoc
 * --descriptor_set_out`. We resolve dependencies between FileDescriptors
 * topologically so any service can be looked up by its fully-qualified name
 * (e.g. `cline.UiService`) and a method name (e.g. `scrollToSettings`).
 */
class DescriptorPool private constructor(
    private val serviceByName: Map<String, Descriptors.ServiceDescriptor>,
) {

    /** Resolved metadata for a single RPC. */
    data class MethodInfo(
        val serviceName: String,
        val methodName: String,
        val requestType: Descriptors.Descriptor,
        val responseType: Descriptors.Descriptor,
        val isClientStreaming: Boolean,
        val isServerStreaming: Boolean,
    )

    fun lookupMethod(serviceFqn: String, methodName: String): MethodInfo {
        val service = serviceByName[serviceFqn]
            ?: throw NoSuchElementException("Unknown gRPC service: $serviceFqn")
        val method = service.findMethodByName(methodName)
            ?: throw NoSuchElementException("Unknown method '$methodName' on service $serviceFqn")
        return MethodInfo(
            serviceName = service.fullName,
            methodName = method.name,
            requestType = method.inputType,
            responseType = method.outputType,
            isClientStreaming = method.isClientStreaming,
            isServerStreaming = method.isServerStreaming,
        )
    }

    fun serviceNames(): Set<String> = serviceByName.keys

    companion object {
        /** Build a pool from a descriptor set found on the classpath. */
        fun fromClasspath(resourcePath: String): DescriptorPool {
            val stream = DescriptorPool::class.java.classLoader.getResourceAsStream(resourcePath)
                ?: throw IllegalStateException("Resource not found on classpath: $resourcePath")
            return stream.use { fromBytes(it.readAllBytes()) }
        }

        fun fromBytes(bytes: ByteArray): DescriptorPool {
            val set = FileDescriptorSet.parseFrom(bytes)
            val resolved = resolveAll(set.fileList)
            val services = resolved.values.flatMap { it.services }
            return DescriptorPool(services.associateBy { it.fullName })
        }

        /**
         * Topologically build [Descriptors.FileDescriptor] for every entry in [files],
         * resolving each file's `dependency` list against already-built descriptors.
         *
         * If the descriptor set is missing a dependency we throw — better to fail
         * loudly at startup than to mysteriously not find a service.
         */
        private fun resolveAll(files: List<FileDescriptorProto>): Map<String, Descriptors.FileDescriptor> {
            val byName = files.associateBy { it.name }
            val built = HashMap<String, Descriptors.FileDescriptor>()
            val visiting = HashSet<String>()

            fun build(name: String): Descriptors.FileDescriptor {
                built[name]?.let { return it }
                check(visiting.add(name)) { "Circular proto dependency through $name" }
                val proto = byName[name]
                    ?: throw IllegalStateException("Descriptor set missing referenced file: $name")
                val deps = proto.dependencyList.map { build(it) }.toTypedArray()
                val fd = Descriptors.FileDescriptor.buildFrom(proto, deps)
                visiting.remove(name)
                built[name] = fd
                return fd
            }

            files.forEach { build(it.name) }
            return built
        }
    }
}
