package noppes.npcs.roles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JobTypeTest {

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11})
    void idsMapBothWays(int id) {
        assertEquals(id, JobType.byId(id).id());
    }

    @Test
    void everyTypeHasItsOwnId() {
        for (JobType type : JobType.values()) {
            assertSame(type, JobType.byId(type.id()), type.name());
        }
    }

    @Test
    void the1122IdsAreKept() {
        assertSame(JobType.NONE, JobType.byId(0));
        assertSame(JobType.BARD, JobType.byId(1));
        assertSame(JobType.HEALER, JobType.byId(2));
        assertSame(JobType.GUARD, JobType.byId(3));
        assertSame(JobType.ITEM_GIVER, JobType.byId(4));
        assertSame(JobType.FOLLOWER, JobType.byId(5));
        assertSame(JobType.SPAWNER, JobType.byId(6));
        assertSame(JobType.CONVERSATION, JobType.byId(7));
        assertSame(JobType.CHUNK_LOADER, JobType.byId(8));
        assertSame(JobType.PUPPET, JobType.byId(9));
        assertSame(JobType.BUILDER, JobType.byId(10));
        assertSame(JobType.FARMER, JobType.byId(11));
    }

    @ParameterizedTest
    @ValueSource(ints = {12, -1, 100, Integer.MIN_VALUE})
    void unknownIdsAreNone(int id) {
        assertSame(JobType.NONE, JobType.byId(id));
    }
}
