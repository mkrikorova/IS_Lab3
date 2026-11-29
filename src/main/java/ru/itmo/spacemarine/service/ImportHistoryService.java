package ru.itmo.spacemarine.service;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import ru.itmo.spacemarine.dto.ImportOperationDto;
import ru.itmo.spacemarine.dto.PageDto;
import ru.itmo.spacemarine.model.ImportOperation;
import ru.itmo.spacemarine.model.ImportStatus;
import ru.itmo.spacemarine.service.exception.ConflictException;
import ru.itmo.spacemarine.storage.ImportObjectStore;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import ru.itmo.spacemarine.repository.ImportOperationRepository;
import ru.itmo.spacemarine.repository.UserRepository;
import ru.itmo.spacemarine.security.AccessPolicy;
import ru.itmo.spacemarine.security.UserPrincipal;
import ru.itmo.spacemarine.service.event.ChangeEvent;
import ru.itmo.spacemarine.service.exception.BadRequestException;
import ru.itmo.spacemarine.service.exception.NotFoundException;

@ApplicationScoped
public class ImportHistoryService {

    private static final String ENTITY = "import";
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_ERROR_LENGTH = 4000;

    @Inject
    private ImportOperationRepository repository;
    @Inject
    private UserRepository users;
    @Inject
    private AccessPolicy access;
    @Inject
    private Event<ChangeEvent> events;

    @Inject
    private ImportObjectStore objects;

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public int start(int userId, String fileName) {
        ImportOperation op = repository.save(new ImportOperation(users.get(userId), fileName, "imports/" + UUID.randomUUID()));
        events.fire(new ChangeEvent(ENTITY, ChangeEvent.Action.CREATED, op.getId()));
        return op.getId();
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void prepareFile(int operationId, byte[] content) {
        ImportOperation operation = lockInProgress(operationId);
        objects.put(operation.getObjectKey(), content);
    }

    @Transactional(Transactional.TxType.MANDATORY)
    public ImportOperation lockInProgress(int operationId) {
        ImportOperation operation = lock(operationId);
        if (operation.getStatus() != ImportStatus.IN_PROGRESS) {
            throw new ConflictException("Операция импорта уже завершена");
        }
        return operation;
    }

    @Transactional(Transactional.TxType.MANDATORY)
    public void succeed(ImportOperation operation, int added, int skipped) {
        operation.succeed(added, skipped);
        repository.flush();
        events.fire(new ChangeEvent(ENTITY, ChangeEvent.Action.UPDATED, operation.getId()));
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void fail(int operationId, String message, boolean mightHaveObject) {
        ImportOperation operation = lock(operationId);
        if (operation.getStatus() != ImportStatus.IN_PROGRESS) return;
        String m = message == null ? "Неизвестная ошибка" : message;
        if (!mightHaveObject) operation.clearObjectKey();
        operation.fail(m.length() > MAX_ERROR_LENGTH ? m.substring(0, MAX_ERROR_LENGTH - 1) + "…" : m);
        events.fire(new ChangeEvent(ENTITY, ChangeEvent.Action.UPDATED, operationId));
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void cleanFailed(int operationId, ZonedDateTime cutoff) {
        ImportOperation operation = lock(operationId);
        if (operation.getStatus() == ImportStatus.FAILED && operation.getObjectKey() != null) {
            objects.delete(operation.getObjectKey());
            if (cutoff != null && operation.getFinishedAt().isBefore(cutoff)) operation.clearObjectKey();
        }
    }

    @Transactional
    public List<Integer> recoveryCandidates(ZonedDateTime cutoff) {
        return repository.recoveryCandidates(cutoff);
    }

    @Transactional
    public FileReference file(int operationId) {
        UserPrincipal user = access.requireUser();
        ImportOperation operation = repository.findById(operationId).orElseThrow(ImportHistoryService::missingFile);
        if ((!user.isAdmin() && !operation.getUser().getId().equals(user.id()))
                || operation.getStatus() != ImportStatus.SUCCESS || operation.getObjectKey() == null) {
            throw missingFile();
        }
        return new FileReference(operation.getObjectKey(), operation.getFileName());
    }

    private static NotFoundException missingFile() {
        return new NotFoundException("Файл импорта не найден");
    }

    public record FileReference(String key, String fileName) {}

    /** Обычный пользователь видит только свои операции, администратор — все. */
    @Transactional
    public PageDto<ImportOperationDto> page(int page, int size) {
        UserPrincipal user = access.requireUser();
        if (page < 0) throw new BadRequestException("page не может быть отрицательным");
        if (size < 1 || size > MAX_PAGE_SIZE) throw new BadRequestException("size должен быть от 1 до " + MAX_PAGE_SIZE);
        Integer filter = user.isAdmin() ? null : user.id();
        return new PageDto<>(
                repository.findPage(filter, page, size).stream().map(ImportHistoryService::toDto).toList(),
                page, size, repository.count(filter));
    }

    private ImportOperation lock(int id) {
        return repository.lock(id)
                .orElseThrow(() -> new NotFoundException("Операция импорта с id=" + id + " не найдена"));
    }

    private static ImportOperationDto toDto(ImportOperation o) {
        ImportOperationDto d = new ImportOperationDto();
        d.id = o.getId();
        d.status = o.getStatus();
        d.userId = o.getUser().getId();
        d.userLogin = o.getUser().getLogin();
        d.fileName = o.getFileName();
        d.fileAvailable = o.getStatus() == ImportStatus.SUCCESS && o.getObjectKey() != null;
        d.addedCount = o.getAddedCount();
        d.skippedCount = o.getSkippedCount();
        d.errorMessage = o.getErrorMessage();
        d.startedAt = o.getStartedAt();
        d.finishedAt = o.getFinishedAt();
        return d;
    }
}
