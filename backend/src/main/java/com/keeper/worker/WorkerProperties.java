package com.keeper.worker;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "keeper")
public class WorkerProperties {

    private boolean allowRealTargets = false;
    private int leaseSeconds = 30;
    private int connectTimeoutMs = 2000;
    private Worker worker = new Worker();
    private Retry retry = new Retry();
    private LeaseReaperConfig leaseReaper = new LeaseReaperConfig();

    public static class Worker {
        private boolean enabled = true;
        private long pollMs = 1000;
        private int batch = 10;
        private int concurrency = 6;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public long getPollMs() {
            return pollMs;
        }

        public void setPollMs(long pollMs) {
            this.pollMs = pollMs;
        }

        public int getBatch() {
            return batch;
        }

        public void setBatch(int batch) {
            this.batch = batch;
        }

        public int getConcurrency() {
            return concurrency;
        }

        public void setConcurrency(int concurrency) {
            this.concurrency = concurrency;
        }
    }

    public static class Retry {
        private long baseSeconds = 5;
        private long maxSeconds = 120;
        private double jitter = 0.2;

        public long getBaseSeconds() {
            return baseSeconds;
        }

        public void setBaseSeconds(long baseSeconds) {
            this.baseSeconds = baseSeconds;
        }

        public long getMaxSeconds() {
            return maxSeconds;
        }

        public void setMaxSeconds(long maxSeconds) {
            this.maxSeconds = maxSeconds;
        }

        public double getJitter() {
            return jitter;
        }

        public void setJitter(double jitter) {
            this.jitter = jitter;
        }
    }

    public static class LeaseReaperConfig {
        private long intervalMs = 15000;

        public long getIntervalMs() {
            return intervalMs;
        }

        public void setIntervalMs(long intervalMs) {
            this.intervalMs = intervalMs;
        }
    }

    public boolean isAllowRealTargets() {
        return allowRealTargets;
    }

    public void setAllowRealTargets(boolean allowRealTargets) {
        this.allowRealTargets = allowRealTargets;
    }

    public int getLeaseSeconds() {
        return leaseSeconds;
    }

    public void setLeaseSeconds(int leaseSeconds) {
        this.leaseSeconds = leaseSeconds;
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(int connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public Worker getWorker() {
        return worker;
    }

    public void setWorker(Worker worker) {
        this.worker = worker;
    }

    public Retry getRetry() {
        return retry;
    }

    public void setRetry(Retry retry) {
        this.retry = retry;
    }

    public LeaseReaperConfig getLeaseReaper() {
        return leaseReaper;
    }

    public void setLeaseReaper(LeaseReaperConfig leaseReaper) {
        this.leaseReaper = leaseReaper;
    }
}
