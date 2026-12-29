package com.example.loanportal;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.util.unit.DataSize;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Refuses a request body larger than {@code loanportal.max-request-body} with a 413 (LP-20 AC-23, D-13). A body that
 * declares its length is refused before any of it is read; one that doesn't (chunked) is read here, no further than one
 * byte past the limit.
 * <p>
 * Not a bean: Spring Boot would then also run it outside the security chain, before the token and role checks.
 * {@link SecurityConfiguration} adds it after them.
 */
class RequestBodyLimitFilter extends OncePerRequestFilter {

	private final int limit;

	private final String detail;

	RequestBodyLimitFilter(DataSize limit) {
		this.limit = Math.toIntExact(limit.toBytes());
		boolean wholeKilobytes = limit.equals(DataSize.ofKilobytes(limit.toKilobytes()));
		this.detail = "The request body is larger than the limit of "
				+ (wholeKilobytes ? limit.toKilobytes() + " KB" : limit.toBytes() + " bytes");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		long declared = request.getContentLengthLong();
		if (declared > this.limit) {
			refuse(request, response);
			return;
		}
		if (declared >= 0) {
			// The server hands on no more bytes than the length the request declared.
			chain.doFilter(request, response);
			return;
		}
		byte[] body = request.getInputStream().readNBytes(this.limit + 1);
		if (body.length > this.limit) {
			refuse(request, response);
			return;
		}
		chain.doFilter(new ReadRequest(request, body), response);
	}

	private void refuse(HttpServletRequest request, HttpServletResponse response) throws IOException {
		SecurityConfiguration.writeProblem(request, response, HttpStatus.CONTENT_TOO_LARGE, this.detail);
	}

	/** A request whose body has been read, handing the same bytes on. */
	private static final class ReadRequest extends HttpServletRequestWrapper {

		private final ServletInputStream body;

		ReadRequest(HttpServletRequest request, byte[] body) {
			super(request);
			this.body = new ReadBody(body);
		}

		@Override
		public ServletInputStream getInputStream() {
			return this.body;
		}

		@Override
		public BufferedReader getReader() {
			String encoding = getCharacterEncoding();
			return new BufferedReader(new InputStreamReader(this.body,
					(encoding != null) ? Charset.forName(encoding) : StandardCharsets.UTF_8));
		}

	}

	private static final class ReadBody extends ServletInputStream {

		private final ByteArrayInputStream bytes;

		ReadBody(byte[] bytes) {
			this.bytes = new ByteArrayInputStream(bytes);
		}

		@Override
		public int read() {
			return this.bytes.read();
		}

		@Override
		public int read(byte[] buffer, int offset, int length) {
			return this.bytes.read(buffer, offset, length);
		}

		@Override
		public boolean isFinished() {
			return this.bytes.available() == 0;
		}

		@Override
		public boolean isReady() {
			return true;
		}

		/** Only for asynchronous reading, which this application doesn't use. */
		@Override
		public void setReadListener(ReadListener listener) {
			throw new UnsupportedOperationException();
		}

	}

}
