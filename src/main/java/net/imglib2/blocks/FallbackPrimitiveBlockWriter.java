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

import java.util.function.BiConsumer;

import net.imglib2.Interval;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.basictypeaccess.array.ArrayDataAccess;
import net.imglib2.loops.ClassCopyProvider;
import net.imglib2.loops.LoopBuilder;
import net.imglib2.type.NativeType;
import net.imglib2.type.NativeTypeFactory;
import net.imglib2.type.Type;
import net.imglib2.util.Cast;
import net.imglib2.util.Intervals;
import net.imglib2.view.Views;

/**
 * Fall-back {@link PrimitiveBlockWriter} implementation, based on {@code
 * LoopBuilder}.
 * <p>
 * Pixels of the block outside the target interval are skipped. (This is an
 * implementation detail: {@link PrimitiveBlockWriter} leaves writing outside
 * the target undefined.)
 *
 * @author Tobias Pietzsch
 * @author Michael Innerberger
 */
// NB: The COPY_ACTIONS ClassCopyProvider logic is lifted from Michael
// Innerberger's work on https://github.com/imglib/imglib2-algorithm/pull/112
class FallbackPrimitiveBlockWriter< T extends NativeType< T >, A extends ArrayDataAccess< A > > implements PrimitiveBlockWriter< T >
{
	private final RandomAccessibleInterval< T > target;

	private final T type;

	private final PrimitiveTypeProperties< ?, A > primitiveTypeProperties;

	private final NativeTypeFactory< T, A > nativeTypeFactory;

	private final BiConsumer< T, T > copy;

	public FallbackPrimitiveBlockWriter( final RandomAccessibleInterval< T > target, final T type )
	{
		this.target = target;
		this.type = type;

		if ( type.getEntitiesPerPixel().getRatio() != 1 )
			throw new IllegalArgumentException( "Types with entitiesPerPixel != 1 are not supported" );

		nativeTypeFactory = Cast.unchecked( type.getNativeTypeFactory() );
		primitiveTypeProperties = Cast.unchecked( PrimitiveTypeProperties.get( nativeTypeFactory.getPrimitiveType() ) );
		copy = copyAction( type );
	}

	@Override
	public T getType()
	{
		return type;
	}

	@Override
	public int numDimensions()
	{
		return target.numDimensions();
	}

	@Override
	public void write( final Interval interval, final Object src )
	{
		final ArrayImg< T, A > img = new ArrayImg<>( primitiveTypeProperties.wrap( src ), interval.dimensionsAsLongArray(), type.getEntitiesPerPixel() );
		img.setLinkedType( nativeTypeFactory.createLinkedType( img ) );

		final Interval clipped = Intervals.intersect( interval, target );
		if ( Intervals.isEmpty( clipped ) )
			return;

		final RandomAccessibleInterval< T > values = Intervals.equals( clipped, interval )
				? img
				: Views.interval( Views.translate( img, interval.minAsLongArray() ), clipped );
		LoopBuilder.setImages( values, Views.interval( target, clipped ) ).forEachPixel( copy );
	}

	@Override
	public PrimitiveBlockWriter< T > independentCopy()
	{
		// NB FallbackPrimitiveBlockWriter is stateless
		return this;
	}

	@Override
	public PrimitiveBlockWriter< T > threadSafe()
	{
		return this;
	}

	/**
	 * Copies of {@link CopyAction}, one per target type class.
	 * <p>
	 * LoopBuilder compiles one loop per action class. Separate classes keep the
	 * JIT profiles of the target types apart. A shared action makes whichever
	 * type runs second much slower on Java 8.
	 */
	@SuppressWarnings( "rawtypes" )
	private static final ClassCopyProvider< BiConsumer > COPY_ACTIONS = new ClassCopyProvider<>( CopyAction.class, BiConsumer.class );

	private static < T extends Type< T > > BiConsumer< T, T > copyAction( final T type )
	{
		return Cast.unchecked( COPY_ACTIONS.newInstanceForKey( type.getClass() ) );
	}

	/**
	 * Sets the second argument to the first. Public, so that
	 * {@link ClassCopyProvider} can copy it.
	 */
	public static final class CopyAction< T extends Type< T > > implements BiConsumer< T, T >
	{
		@Override
		public void accept( final T source, final T target )
		{
			target.set( source );
		}
	}
}
