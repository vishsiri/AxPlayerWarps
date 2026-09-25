package com.artillexstudios.axplayerwarps.hooks.currency;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CurrencyHookTest {
    private static final UUID PLAYER_ID = UUID.randomUUID();

    @Test
    void rejectsInsufficientBalanceWithoutWithdrawing() {
        TestCurrency currency = new TestCurrency(9, true);

        assertFalse(currency.takeBalanceIfEnough(PLAYER_ID, 10));
        assertEquals(9, currency.balance.get());
    }

    @Test
    void rejectsProviderThatReportsSuccessWithoutChangingBalance() {
        TestCurrency currency = new TestCurrency(100, false);

        assertFalse(currency.takeBalanceIfEnough(PLAYER_ID, 10));
        assertEquals(100, currency.balance.get());
    }

    @Test
    void rejectsInvalidAmounts() {
        TestCurrency currency = new TestCurrency(100, true);

        assertFalse(currency.takeBalanceIfEnough(PLAYER_ID, -1));
        assertFalse(currency.takeBalanceIfEnough(PLAYER_ID, Double.NaN));
        assertFalse(currency.takeBalanceIfEnough(PLAYER_ID, Double.POSITIVE_INFINITY));
        assertEquals(100, currency.balance.get());
    }

    @Test
    void concurrentWithdrawalsCannotSpendMoreThanTheBalance() throws Exception {
        TestCurrency currency = new TestCurrency(100, true);
        ExecutorService executor = Executors.newFixedThreadPool(16);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> attempts = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                attempts.add(executor.submit(() -> {
                    start.await();
                    return currency.takeBalanceIfEnough(PLAYER_ID, 10);
                }));
            }
            start.countDown();

            int successes = 0;
            for (Future<Boolean> attempt : attempts) {
                if (attempt.get()) {
                    successes++;
                }
            }

            assertEquals(10, successes);
            assertEquals(0, currency.balance.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void zeroAmountIsANoOp() {
        TestCurrency currency = new TestCurrency(100, true);

        assertTrue(currency.takeBalanceIfEnough(PLAYER_ID, 0));
        assertEquals(100, currency.balance.get());
    }

    private static final class TestCurrency implements CurrencyHook {
        private final AtomicInteger balance;
        private final boolean appliesWithdrawals;

        private TestCurrency(int balance, boolean appliesWithdrawals) {
            this.balance = new AtomicInteger(balance);
            this.appliesWithdrawals = appliesWithdrawals;
        }

        @Override
        public void setup() {
        }

        @Override
        public String getName() {
            return "test";
        }

        @Override
        public String getDisplayName() {
            return "%price%";
        }

        @Override
        public boolean worksOffline() {
            return true;
        }

        @Override
        public boolean usesDouble() {
            return false;
        }

        @Override
        public boolean isPersistent() {
            return false;
        }

        @Override
        public double getBalance(UUID player) {
            return balance.get();
        }

        @Override
        public void giveBalance(UUID player, double amount) {
            balance.addAndGet((int) amount);
        }

        @Override
        public void takeBalance(UUID player, double amount) {
            if (appliesWithdrawals) {
                balance.addAndGet((int) -amount);
            }
        }
    }
}
