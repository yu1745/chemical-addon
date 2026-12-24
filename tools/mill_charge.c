/* Discrete element simulation of grinding media in a turning drum; see gen_mill_charge.py.
 * Units: 1/16 block, seconds. usage: mill_charge <rods 0|1> <R> <L> <drum rpm> <settle s> <record s> <fps> <seed> r1 n1 [r2 n2 ...]
 * Prints per frame and body: x y z spin-angle. rpm > 0 turns from +x to +y.
 * Prints to stderr per impact, a contact that closes faster than QUIET: seconds since settling, body,
 * body it hits or -1 lining, -2 end wall, closing speed, impulse of the blow. */
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#define MAX 400
static double p[MAX][3], v[MAX][3], w[MAX][3], f[MAX][3], t[MAX][3], r[MAX], m[MAX], I[MAX], a[MAX];
static const double G = 157, OM = 1100, ZETA = 0.3; /* gravity, contact frequency, damping */
#define QUIET 4.
#define BLOW .004 /* s; what a contact still pushes after this is weight, not blow */
static double now, since[MAX][MAX + 2], closing[MAX][MAX + 2], blow[MAX][MAX + 2];
static char touching[MAX][MAX + 2];
static double rnd(void) { return rand() / (RAND_MAX + 1.0); }
/* contact of body i with something whose surface moves at u; n points from i to it, d = overlap */
static double hit, force; /* closing speed and push of the last contact */
static void contact(int i, int j, const double n[3], double d, const double *u, double mu) {
	double me = j >= 0 ? m[i] * m[j] / (m[i] + m[j]) : m[i], rel[3], vn = 0;
	double ci[3] = {w[i][1] * n[2] - w[i][2] * n[1], w[i][2] * n[0] - w[i][0] * n[2], w[i][0] * n[1] - w[i][1] * n[0]};
	for (int k = 0; k < 3; k++) rel[k] = v[i][k] + r[i] * ci[k];
	if (j >= 0) {
		double cj[3] = {w[j][1] * n[2] - w[j][2] * n[1], w[j][2] * n[0] - w[j][0] * n[2], w[j][0] * n[1] - w[j][1] * n[0]};
		for (int k = 0; k < 3; k++) rel[k] -= v[j][k] - r[j] * cj[k];
	} else for (int k = 0; k < 3; k++) rel[k] -= u[k];
	for (int k = 0; k < 3; k++) vn += rel[k] * n[k];
	double fn = me * (OM * OM * d + 2 * ZETA * OM * vn);
	if (fn < 0) fn = 0;
	hit = vn; force = fn;
	double tv[3], s = 0;
	for (int k = 0; k < 3; k++) { tv[k] = rel[k] - vn * n[k]; s += tv[k] * tv[k]; }
	s = sqrt(s) + 1e-9;
	double ft = fmin(mu * fn, 0.25 * me * OM * s), F[3];
	for (int k = 0; k < 3; k++) { F[k] = -fn * n[k] - ft * tv[k] / s; f[i][k] += F[k]; if (j >= 0) f[j][k] -= F[k]; }
	double T[3] = {n[1] * F[2] - n[2] * F[1], n[2] * F[0] - n[0] * F[2], n[0] * F[1] - n[1] * F[0]};
	for (int k = 0; k < 3; k++) { t[i][k] += r[i] * T[k]; if (j >= 0) t[j][k] += r[j] * T[k]; }
}
static void report(int i, int s, double settle) {
	if (closing[i][s] > QUIET && since[i][s] >= settle)
		fprintf(stderr, "%.5f %d %d %.2f %.2f\n", since[i][s] - settle, i, s < MAX ? s : MAX - 1 - s, closing[i][s], blow[i][s]);
	closing[i][s] = 0;
}
/* follows contact s of body i, a body or MAX lining, MAX + 1 end wall, through each step */
static void listen(int i, int s, int touch, double vn, double push, double settle) {
	if (touch && !touching[i][s]) { since[i][s] = now; closing[i][s] = vn; blow[i][s] = 0; }
	if (touch) blow[i][s] += push;
	if (closing[i][s] && (!touch || now - since[i][s] > BLOW)) report(i, s, settle);
	touching[i][s] = touch;
}
int main(int c, char **q) {
	int rods = atoi(q[1]), N = 0;
	double R = atof(q[2]), L = atof(q[3]), om = atof(q[4]) * M_PI / 30, settle = atof(q[5]), rec = atof(q[6]), fps = atof(q[7]);
	srand(atoi(q[8]));
	for (int k = 9; k + 1 < c; k += 2) for (int i = 0; i < atoi(q[k + 1]); i++) r[N++] = atof(q[k]);
	for (int i = 0; i < N; i++) { /* start apart from each other */
		m[i] = rods ? r[i] * r[i] : r[i] * r[i] * r[i];
		I[i] = (rods ? .5 : .4) * m[i] * r[i] * r[i];
		for (int ok = 0, tries = 0; !ok; tries++) {
			double q0 = (R - r[i] - .1) * sqrt(rnd()), h = rnd() * 2 * M_PI;
			p[i][0] = q0 * cos(h); p[i][1] = q0 * sin(h); p[i][2] = rods ? 0 : (rnd() - .5) * (L - 2 * r[i]);
			ok = 1;
			for (int j = 0; j < i; j++) {
				double d2 = 0;
				for (int k = 0; k < 3; k++) d2 += pow(p[i][k] - p[j][k], 2);
				if (d2 < pow((r[i] + r[j]) * (tries > 20000 ? .8 : 1), 2)) ok = 0;
			}
		}
	}
	double dt = 1 / (OM * 18), next = settle;
	for (long s = 0; s * dt < settle + rec; s++) {
		now = s * dt;
		for (int i = 0; i < N; i++) { f[i][0] = f[i][2] = 0; f[i][1] = -G * m[i]; t[i][0] = t[i][1] = t[i][2] = 0; }
		for (int i = 0; i < N; i++) {
			for (int j = i + 1; j < N; j++) {
				double n[3], d2 = 0, rr = r[i] + r[j];
				for (int k = 0; k < 3; k++) { n[k] = p[j][k] - p[i][k]; d2 += n[k] * n[k]; }
				if (d2 >= rr * rr || d2 < 1e-9) {
					if (touching[i][j]) listen(i, j, 0, 0, 0, settle);
					continue;
				}
				double d = sqrt(d2);
				for (int k = 0; k < 3; k++) n[k] /= d;
				contact(i, j, n, rr - d, 0, .45);
				listen(i, j, 1, hit, force * dt, settle);
			}
			double d = hypot(p[i][0], p[i][1]);
			if (d + r[i] > R) {
				double n[3] = {p[i][0] / d, p[i][1] / d, 0}, u[3] = {-om * R * n[1], om * R * n[0], 0};
				contact(i, -1, n, d + r[i] - R, u, 1.2); /* the liners grip */
				listen(i, MAX, 1, hit, force * dt, settle);
			} else if (touching[i][MAX]) listen(i, MAX, 0, 0, 0, settle);
			int end = 0;
			if (!rods) for (int e = -1; e <= 1; e += 2) if (e * p[i][2] + r[i] > L / 2) {
				double n[3] = {0, 0, e}, u[3] = {-om * p[i][1], om * p[i][0], 0};
				contact(i, -1, n, e * p[i][2] + r[i] - L / 2, u, .2);
				listen(i, MAX + 1, end = 1, hit, force * dt, settle);
			}
			if (!end && touching[i][MAX + 1]) listen(i, MAX + 1, 0, 0, 0, settle);
		}
		for (int i = 0; i < N; i++) {
			for (int k = 0; k < 3; k++) { v[i][k] += dt * f[i][k] / m[i]; w[i][k] += dt * t[i][k] / I[i]; p[i][k] += dt * v[i][k]; }
			a[i] += dt * w[i][2];
		}
		if (now >= next) {
			next += 1 / fps;
			for (int i = 0; i < N; i++) printf("%.3f %.3f %.3f %.4f\n", p[i][0], p[i][1], p[i][2], a[i]);
		}
	}
	return 0;
}
