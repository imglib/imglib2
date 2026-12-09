/*-
 * #%L
 * ImgLib2: a general-purpose, multidimensional image processing library.
 * %%
 * Copyright (C) 2009 - 2026 Tobias Pietzsch, Stephan Preibisch, Stephan Saalfeld,
 * John Bogovic, Albert Cardona, Barry DeZonia, Christian Dietz, Jan Funke,
 * Aivar Grislis, Jonathan Hale, Grant Harris, Stefan Helfrich, Mark Hiner,
 * Martin Horn, Steffen Jaensch, Lee Kamentsky, Larry Lindsey, Melissa Linkert,
 * Mark Longair, Brian Northan, Nick Perry, Curtis Rueden, Johannes Schindelin,
 * Jean-Yves Tinevez and Michael Zinsmaier.
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package net.imglib2.blocks;

import static net.imglib2.blocks.PrimitiveBlocks.OnFallback.FAIL;
import static net.imglib2.blocks.PrimitiveBlocks.OnFallback.WARN;

import net.imglib2.EuclideanSpace;
import net.imglib2.Interval;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.Typed;
import net.imglib2.blocks.PrimitiveBlocks.OnFallback;
import net.imglib2.type.NativeType;
import net.imglib2.util.Cast;
import net.imglib2.util.Util;


/**
 * Copy blocks of data from primitive arrays (of the appropriate type) into a
 * {@code NativeType<T>} target. This is the counterpart of {@link
 * PrimitiveBlocks}.
 * <p>
 * Use the static method {@link PrimitiveBlockWriter#of(RandomAccessibleInterval)
 * PrimitiveBlockWriter.of} to create a {@code PrimitiveBlockWriter} for a
 * {@code RandomAccessibleInterval} target.
 * Then use the {@link PrimitiveBlockWriter#write} method, to copy flat
 * primitive arrays into blocks of the target.
 * <p>
 * {@link PrimitiveBlockWriter#of(RandomAccessibleInterval) PrimitiveBlockWriter.of}
 * understands View constructions that ultimately end in {@code CellImg},
 * {@code ArrayImg}, or {@code PlanarImg}, consisting of intervals,
 * translations, axis permutations and inversions, and hyper-slicing. For
 * example, the following will work:
 * <pre>{@code
 * 		ArrayImg< UnsignedByteType, ? > img3D;
 * 		RandomAccessibleInterval< UnsignedByteType > view =
 * 				Views.hyperSlice(
 * 						Views.zeroMin(
 * 								Views.rotate( img3D, 1, 0 )
 * 						),
 * 						2, 80 );
 * 		PrimitiveBlockWriter< UnsignedByteType > writer = PrimitiveBlockWriter.of( view );
 *
 * 		final byte[] data = new byte[ 40 * 50 ];
 * 		writer.write( new int[] { 10, 20 }, data, new int[] { 40, 50 } );
 * }</pre>
 * <p>
 * If a target {@code RandomAccessibleInterval} cannot be understood, {@link
 * PrimitiveBlockWriter#of(RandomAccessibleInterval) PrimitiveBlockWriter.of} will
 * return a fall-back implementation (based on {@code LoopBuilder}).
 * <p>
 * With the optional {@link OnFallback OnFallback} argument to {@link
 * PrimitiveBlockWriter#of(RandomAccessibleInterval, OnFallback) PrimitiveBlockWriter.of}
 * it can be configured, whether
 * fall-back should be silently accepted ({@link OnFallback#ACCEPT ACCEPT}),
 * a warning should be printed ({@link OnFallback#WARN WARN}), or
 * an {@code IllegalArgumentException} thrown ({@link OnFallback#FAIL FAIL}).
 * The warning/exception message explains why the target {@code RandomAccessibleInterval}
 * requires fall-back.
 * <p>
 * Read-only converters ({@code Converters.convert} with a {@code Converter})
 * and out-of-bounds extensions are not supported at all, not even by the
 * fall-back: writes would be lost, or (for border and mirror extensions) land
 * on image pixels. Also, the pixel type {@code T} must map one-to-one to a
 * primitive type.
 * <p>
 * Blocks must be contained in the target interval. Writing a block that is
 * not is undefined behavior.
 * <p>
 * Implementations are not thread-safe in general. Use {@link #threadSafe()} to
 * obtain a thread-safe instance (implemented using {@link ThreadLocal} copies).
 * Concurrent writes must go to disjoint blocks. E.g.,
 * <pre>{@code
 * 		PrimitiveBlockWriter< FloatType > writer = PrimitiveBlockWriter.of( view ).threadSafe();
 * }</pre>
 *
 * @param <T>
 * 		pixel type
 */
public interface PrimitiveBlockWriter< T extends NativeType< T > > extends Typed< T >, EuclideanSpace
{
	/**
	 * Copy a block from primitive arrays (of the appropriate type) into the
	 * ({@code T}-typed) target.
	 *
	 * @param interval
	 * 		position and size of the block to write. Must be contained in the
	 * 		target interval, otherwise the behavior is undefined.
	 * @param src
	 * 		primitive array to copy from. Must correspond to {@code T}, for
	 *      example, if {@code T} is {@code UnsignedByteType} then {@code src} must
	 *      be {@code byte[]}.
	 */
	void write( Interval interval, Object src );

	/**
	 * Copy a block from primitive arrays (of the appropriate type) into the
	 * ({@code T}-typed) target.
	 *
	 * @param destPos
	 * 		min coordinate of the block to write
	 * @param src
	 * 		primitive array to copy from. Must correspond to {@code T}, for
	 *      example, if {@code T} is {@code UnsignedByteType} then {@code src} must
	 *      be {@code byte[]}.
	 * @param size
	 * 		the size of the block to write
	 */
	default void write( long[] destPos, Object src, int[] size )
	{
		write( BlockInterval.wrap( destPos, size ), src );
	}

	/**
	 * Copy a block from primitive arrays (of the appropriate type) into the
	 * ({@code T}-typed) target.
	 *
	 * @param destPos
	 * 		min coordinate of the block to write
	 * @param src
	 * 		primitive array to copy from. Must correspond to {@code T}, for
	 *      example, if {@code T} is {@code UnsignedByteType} then {@code src} must
	 *      be {@code byte[]}.
	 * @param size
	 * 		the size of the block to write
	 */
	default void write( int[] destPos, Object src, int[] size )
	{
		write( Util.int2long( destPos ), src, size );
	}

	/**
	 * Get a thread-safe version of this {@code PrimitiveBlockWriter}.
	 * (Implemented as a wrapper that makes {@link ThreadLocal} copies).
	 */
	PrimitiveBlockWriter< T > threadSafe();

	PrimitiveBlockWriter< T > independentCopy();

	/**
	 * Create a {@code PrimitiveBlockWriter} for a {@code RandomAccessibleInterval}
	 * target. View constructions (without converters or out-of-bounds
	 * extensions) that ultimately end in {@code CellImg}, {@code ArrayImg},
	 * etc. are understood
	 * and will be handled by an optimized writer.
	 * <p>
	 * If the target {@code RandomAccessibleInterval} cannot be understood, a warning
	 * is printed, and a fall-back implementation (based on {@code LoopBuilder})
	 * is returned.
	 * <p>
	 * The returned {@code PrimitiveBlockWriter} is not thread-safe in general.
	 * Use {@link #threadSafe()} to obtain a thread-safe instance, e.g., {@code
	 * PrimitiveBlockWriter.of(view).threadSafe()}.
	 *
	 * @param target the target
	 * @return a {@code PrimitiveBlockWriter} for {@code target}.
	 * @param <T> pixel type
	 */
	static < T extends NativeType< T > > PrimitiveBlockWriter< T > of(
			RandomAccessibleInterval< T > target )
	{
		return of( target, WARN );
	}

	/**
	 * Create a {@code PrimitiveBlockWriter} for a {@code RandomAccessibleInterval}
	 * target. View constructions (without converters or out-of-bounds
	 * extensions) that ultimately end in {@code CellImg}, {@code ArrayImg},
	 * etc. are understood
	 * and will be handled by an optimized writer.
	 * <p>
	 * If the target {@code RandomAccessibleInterval} cannot be understood, a fall-back
	 * implementation (based on {@code LoopBuilder}) has to be used. The {@code
	 * onFallback} argument specifies how to handle this case:
	 * <ul>
	 *     <li>{@link OnFallback#ACCEPT ACCEPT}: silently accept fall-back</li>
	 *     <li>{@link OnFallback#WARN WARN}: accept fall-back, but print a warning explaining why the {@code target} requires fall-back</li>
	 *     <li>{@link OnFallback#FAIL FAIL}: throw {@code IllegalArgumentException} explaining why the {@code target} requires fall-back</li>
	 * </ul>
	 * The returned {@code PrimitiveBlockWriter} is not thread-safe in general.
	 * Use {@link #threadSafe()} to obtain a thread-safe instance, e.g., {@code
	 * PrimitiveBlockWriter.of(view).threadSafe()}.
	 *
	 * @param target the target
	 * @param onFallback how to handle a {@code target} that requires fall-back
	 * @return a {@code PrimitiveBlockWriter} for {@code target}.
	 * @param <T> pixel type
	 */
	static < T extends NativeType< T > > PrimitiveBlockWriter< T > of(
			RandomAccessibleInterval< T > target,
			OnFallback onFallback )
	{
		final ViewPropertiesOrError< T, ? > props = WriterViewAnalyzer.getViewProperties( target );
		if ( props.isFullySupported() )
		{
			return new ViewPrimitiveBlockWriter<>( props.getViewProperties() );
		}
		else if ( props.isSupported() && onFallback != FAIL )
		{
			if ( onFallback == WARN )
				new Throwable( "WARNING: " + props.getErrorMessage() ).printStackTrace();
			return new FallbackPrimitiveBlockWriter<>( target, props.getFallbackProperties().getViewType() );
		}
		throw new IllegalArgumentException( props.getErrorMessage() );
	}

	/**
	 * Whether {@link #of(RandomAccessibleInterval, OnFallback) PrimitiveBlockWriter.of(target, onFallback)}
	 * would succeed, that is, not throw {@code IllegalArgumentException}.
	 * <p>
	 * With {@link OnFallback#FAIL FAIL}, this is {@code true} iff {@code target}
	 * can be handled by the optimized writer. Otherwise
	 * ({@link OnFallback#ACCEPT ACCEPT}, {@link OnFallback#WARN WARN}, it is
	 * {@code true} if {@code target} can be handled at all, by the optimized writer
	 * or by the fall-back implementation.
	 * <p>
	 * This only analyzes the view; it is cheaper than {@code of}, which also
	 * builds the writer.
	 *
	 * @param target
	 * 		the target
	 * @param onFallback
	 * 		how {@link #of} would be asked to handle the fall-back case
	 *
	 * @return {@code true}, if {@code PrimitiveBlockWriter.of( target, onFallback )} would succeed.
	 */
	static boolean isSupported( final RandomAccessibleInterval< ? > target, final OnFallback onFallback )
	{
		final ViewPropertiesOrError< ?, ? > props = WriterViewAnalyzer.getViewProperties( Cast.unchecked( target ) );
		return props.isFullySupported()
				|| ( props.isSupported() && onFallback != FAIL );
	}
}
