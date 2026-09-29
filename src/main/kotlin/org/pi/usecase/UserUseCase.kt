package org.pi.usecase

import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.pi.model.*
import org.pi.repository.*
import org.pi.service.TokenService
import org.pi.utils.*
import org.pi.utils.entities.*
import org.pi.workers.EmailQueue
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64

@ApplicationScoped
class UserUseCase(
    private val users: UserRepositoryJPA,
    private val em: EntityManager,
    private val session: Session,
    private val mailQueue: EmailQueue,
    private val encoder: PasswordEncoder,
    private val tokenService: TokenService,
) {
    @ConfigProperty(name = "app.password-recovery.url")
    lateinit var recoveryUrl: String

    @Transactional
    fun create(user: User): DefaultResponse<User> {
        val normalized = email(user.email)
        if (findUser(normalized) != null) conflict("E-mail já cadastrado.")
        val entity = UserJPA().apply {
            name = required(user.name, "Nome", 100)
            email = normalized
            password = encoder.encode(validPassword(user.password))!!
        }
        users.persistAndFlush(entity)
        return DefaultResponse(entity.toUser().apply { password = null })
    }

    fun login(login: Login): DefaultResponse<Token> {
        val normalized = email(login.email)
        val password = required(login.password, "Senha", 72)
        val user = findUser(normalized)
        if (user == null || user.statusCode != 0 || !encoder.matches(password, user.password))
            throw ApiException(401, "INVALID_CREDENTIALS", "Credenciais inválidas.")
        return DefaultResponse(tokenService.generateToken(user.email, user.sessionVersion))
    }

    @Transactional
    fun recoverPassword(request: PasswordRecovery): DefaultResponse<Boolean> {
        val user = findUser(email(request.email)) ?: return DefaultResponse(true)
        if (user.statusCode != 0) return DefaultResponse(true)
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
        em.persist(PasswordResetJPA().apply {
            this.user = user
            tokenHash = hash(token)
            expiresAt = Instant.now().plusSeconds(1800)
        })
        val separator = if (recoveryUrl.contains("?")) "&" else "?"
        val url = recoveryUrl + separator + "token=" + token
        mailQueue.push(Email(
            subject = "Recuperação de senha",
            content = "<p>Use o link abaixo para redefinir sua senha. Ele expira em 30 minutos.</p>" +
                "<p><a href=\"" + url.replace("&", "&amp;").replace("\"", "&quot;") + "\">Redefinir senha</a></p>" +
                "<p>Se você não solicitou a alteração, ignore este e-mail.</p>",
            to = listOf(user.email), withHtml = true,
        ))
        return DefaultResponse(true)
    }

    @Transactional
    fun resetPassword(request: PasswordReset): DefaultResponse<Boolean> {
        val password = validPassword(request.password)
        val tokenHash = hash(required(request.token, "Token", 128))
        val token = em.createQuery("from PasswordResetJPA where tokenHash = :hash", PasswordResetJPA::class.java)
            .setParameter("hash", tokenHash).setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList.firstOrNull() ?: invalid("Token inválido ou expirado.")
        if (token.usedAt != null || !token.expiresAt.isAfter(Instant.now()) || token.user.statusCode != 0)
            invalid("Token inválido ou expirado.")
        em.lock(token.user, LockModeType.PESSIMISTIC_WRITE)
        token.user.password = encoder.encode(password)!!
        token.user.sessionVersion++
        em.createQuery("update PasswordResetJPA set usedAt = :now where user = :user and usedAt is null")
            .setParameter("now", Instant.now()).setParameter("user", token.user).executeUpdate()
        return DefaultResponse(true)
    }

    @Transactional
    fun changePassword(request: PasswordChange): DefaultResponse<Boolean> {
        val user = currentEntity()
        user.password = encoder.encode(validPassword(request.newPassword))!!
        user.sessionVersion++
        return DefaultResponse(true)
    }

    @Transactional
    fun logout(): DefaultResponse<Boolean> {
        currentEntity().sessionVersion++
        return DefaultResponse(true)
    }

    fun currentUser() = DefaultResponse(session.getUser())

    private fun currentEntity(): UserJPA = users.findById(session.getUser().id!!, LockModeType.PESSIMISTIC_WRITE)
        ?: missing("Usuário")
    private fun findUser(email: String): UserJPA? = users.find("email", email).firstResult<UserJPA>()
    private fun validPassword(value: String?): String {
        if (value == null || value.length < 6 || value.toByteArray(Charsets.UTF_8).size > 72 || value.isBlank())
            invalid("Senha deve ter pelo menos 6 caracteres e até 72 bytes.")
        return value
    }
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
