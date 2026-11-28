package ru.itmo.spacemarine.service;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import ru.itmo.spacemarine.model.Chapter;
import ru.itmo.spacemarine.model.Coordinates;
import ru.itmo.spacemarine.model.MeleeWeapon;
import ru.itmo.spacemarine.model.SpaceMarine;
import ru.itmo.spacemarine.repository.ChapterRepository;
import ru.itmo.spacemarine.repository.CoordinatesRepository;
import ru.itmo.spacemarine.repository.SpaceMarineRepository;
import ru.itmo.spacemarine.service.exception.ConflictException;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Ограничения уникальности предметной области (ЛР2). Проверяются ТОЛЬКО здесь,
 * в бизнес-логике, — в БД соответствующих UNIQUE-ограничений нет:
 * <ol>
 *   <li>название ордена уникально без учёта регистра и лишних пробелов;</li>
 *   <li>пара координат (x, y) уникальна — десантники в одной точке ссылаются на одну запись;</li>
 *   <li>нельзя создать полный дубль десантника (совпадают все поля, кроме id и creationDate;
 *       имя — без учёта регистра).</li>
 * </ol>
 * MANDATORY: проверка имеет смысл только в той же транзакции, что и последующая запись.
 * Схема «проверил — записал» уязвима для гонки при одновременных запросах;
 * как это закрывается уровнем изоляции — см. этап с JMeter.
 */
@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class UniquenessService {

    @Inject
    private ChapterRepository chapters;
    @Inject
    private CoordinatesRepository coordinates;
    @Inject
    private SpaceMarineRepository marines;

    // ---------- 1. Орден ----------

    /** Орден с таким же названием без учёта регистра, кроме excludeId. */
    public Optional<Chapter> findChapterByName(String name, Integer excludeId) {
        String key = Names.key(name);
        return chapters.findNameCandidates(excludeId).stream()
                .filter(c -> Names.key(c.name()).equals(key))
                .findFirst().flatMap(c -> chapters.findById(c.id()));
    }

    /** 409, если название занято. field — поле формы для сообщения. */
    public void requireChapterNameFree(String name, Integer excludeId, String field) {
        findChapterByName(name, excludeId).ifPresent(c -> {
            throw new ConflictException("Орден «" + c.getName() + "» уже существует (номер " + c.getId()
                    + ", командующий " + c.getOwner().getLogin() + "). Название ордена должно быть уникальным"
                    + " без учёта регистра", field);
        });
    }

    // ---------- 2. Координаты ----------

    /** -0.0 и 0.0 в Java различаются (Double.equals), а в PostgreSQL равны — приводим к 0.0. */
    public static double normalizeY(double y) {
        return y + 0.0;
    }

    public Optional<Coordinates> findCoordinates(long x, double y, Integer excludeId) {
        return coordinates.findByXY(x, normalizeY(y), excludeId);
    }

    public void requireCoordinatesFree(long x, double y, Integer excludeId) {
        findCoordinates(x, y, excludeId).ifPresent(c -> {
            throw new ConflictException("Точка (" + c.getX() + "; " + c.getY() + ") уже существует — координаты номер "
                    + c.getId() + ". Пара (x, y) должна быть уникальной: выберите существующие координаты");
        });
    }

    // ---------- 3. Полный дубль десантника ----------

    /**
     * Десантник, совпадающий с m во всех полях, кроме id и creationDate.
     * Имя сравнивается без учёта регистра и лишних пробелов, как название ордена:
     * «Titus» и «titus» с одинаковыми данными — один и тот же десантник.
     */
    public Optional<SpaceMarine> findDuplicate(SpaceMarine m, Integer excludeId) {
        String key = Names.key(m.getName());
        return marines.findDuplicateCandidates(m, excludeId).stream()
                .filter(d -> Names.key(d.getName()).equals(key))
                .findFirst();
    }

    public void requireChapterReassignmentUnique(int fromId, int toId) {
        requireReassignmentUnique(marines.findForChapterReassignment(fromId, toId), fromId,
                m -> m.getChapter().getId(), m -> m.getCoordinates().getId());
    }

    public void requireCoordinatesReassignmentUnique(int fromId, int toId) {
        requireReassignmentUnique(marines.findForCoordinatesReassignment(fromId, toId), fromId,
                m -> m.getCoordinates().getId(), m -> m.getChapter().getId());
    }

    private static void requireReassignmentUnique(List<SpaceMarine> affected, int fromId,
                                                  Function<SpaceMarine, Integer> changedId,
                                                  Function<SpaceMarine, Integer> retainedId) {
        var destination = new HashSet<ReassignedMarine>();
        for (SpaceMarine marine : affected) {
            if (changedId.apply(marine) != fromId) {
                destination.add(ReassignedMarine.key(marine, retainedId.apply(marine)));
            }
        }
        for (SpaceMarine marine : affected) {
            if (changedId.apply(marine) == fromId
                    && !destination.add(ReassignedMarine.key(marine, retainedId.apply(marine)))) {
                throw new ConflictException("После перепривязки появится полный дубль десантника «"
                        + marine.getName() + "». Выберите другое назначение");
            }
        }
    }

    private record ReassignedMarine(String name, int retainedId, long health, Integer heartCount,
                                    int height, MeleeWeapon weapon) {
        static ReassignedMarine key(SpaceMarine marine, int retainedId) {
            return new ReassignedMarine(Names.key(marine.getName()), retainedId, marine.getHealth(),
                    marine.getHeartCount(), marine.getHeight(), marine.getMeleeWeapon());
        }
    }
}
